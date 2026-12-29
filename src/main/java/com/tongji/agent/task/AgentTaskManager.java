package com.tongji.agent.task;

import com.tongji.agent.api.dto.AgentDtos.Stop;
import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.core.AgentRuntime;
import com.tongji.agent.exception.AgentException;
import com.tongji.agent.memory.AgentMemoryService;
import com.tongji.agent.service.AgentTurnStore;
import com.tongji.agent.service.AgentTurnStore.Turn;
import com.tongji.agent.stream.AgentStreamWriter;
import jakarta.annotation.PreDestroy;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;

/**
 * 单实例任务表保存活跃的 SDK 订阅。数据库保存可恢复的对话和最终状态。
 * 每轮只有自己的锁，用户 A 的停止操作不会等待用户 B 的模型执行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentTaskManager {
    private record Key(long user, String request) {}

    private final AgentTurnStore store;
    private final AgentMemoryService memory;
    private final AgentRuntime runtime;
    private final AgentProperties config;
    private final ConcurrentHashMap<Key, Task> tasks = new ConcurrentHashMap<>();
    private final java.util.concurrent.ScheduledExecutorService clock = Executors.newScheduledThreadPool(2);

    public SseEmitter launch(Turn turn) {
        Key key = new Key(turn.user(), turn.request());
        Task task = new Task(key, turn);
        tasks.put(key, task);
        task.start();
        return task.emitter;
    }

    public Stop stop(long user, String request) {
        Task task = tasks.get(new Key(user, request));
        if (task != null) return new Stop(request, task.finish("cancelled", null, null));
        // 已结束的任务已经从内存移除。再次停止时返回真实终态，不覆盖 completed。
        String status = store.answer(user, request).getStatus();
        if ("running".equals(status)) throw AgentException.busy();
        return new Stop(request, status);
    }

    /** 进程崩溃时没有机会执行 finally，超出最大生命周期的记录要释放会话占用。 */
    @Scheduled(fixedDelay = 60000, initialDelay = 10000)
    public void recover() {
        if (config.available()) store.expire(Instant.now().minusSeconds(config.stream().timeoutSeconds() + 30L));
    }

    @PreDestroy
    public void shutdown() {
        clock.shutdownNow();
        tasks.values().forEach(task -> task.finish("cancelled", null, null));
    }

    private final class Task {
        final Key key;
        final Turn turn;
        final SseEmitter emitter;
        final AgentStreamWriter events;
        final StringBuilder text = new StringBuilder();
        private ScheduledFuture<?> heartbeat;
        private ScheduledFuture<?> deadline;
        private Disposable subscription;
        private Thread worker;
        private String terminal;
        private long lastSnapshot = System.nanoTime();

        Task(Key key, Turn turn) {
            this.key = key;
            this.turn = turn;
            // 留出超时后更新数据库并发送 error 事件的时间。
            emitter = new SseEmitter(config.stream().timeoutSeconds() * 1000L + 5000);
            events = new AgentStreamWriter(emitter);
        }

        synchronized void start() {
            if (terminal != null) return;
            emitter.onTimeout(() -> finish("failed", "AGENT_TIMEOUT", null));
            emitter.onError(ex -> finish("cancelled", null, null));
            emitter.onCompletion(() -> finish("cancelled", null, null));
            try {
                events.start(turn);
                int beat = config.stream().heartbeatSeconds();
                heartbeat = clock.scheduleAtFixedRate(this::ping, beat, beat, TimeUnit.SECONDS);
                deadline = clock.schedule(() -> finish("failed", "AGENT_TIMEOUT", null),
                        config.stream().timeoutSeconds(), TimeUnit.SECONDS);
                // 等待流结束的工作放在 Java 21 虚拟线程，避免长时间占用 Tomcat 请求线程。
                worker = Thread.ofVirtual().name("agent-" + turn.request()).start(this::generate);
            } catch (RuntimeException ex) {
                finish("failed", "AGENT_INTERNAL_ERROR", null);
            }
        }

        private void generate() {
            try {
                var history = memory.load(turn);
                if (Thread.currentThread().isInterrupted()) return;
                var usage = runtime.run(history, turn.question(), this::append, this::attach);
                finish("completed", null, usage);
            } catch (RuntimeException ex) {
                log.debug("生成任务 {} 终止，类型 {}", turn.request(), ex.getClass().getSimpleName());
                finish("failed", "AGENT_UNAVAILABLE", null);
            }
        }

        private synchronized void attach(Disposable handle) {
            // 停止可能早于模型连接成功。此时立即取消迟到的订阅。
            if (terminal != null) handle.dispose();
            else subscription = handle;
        }

        private synchronized void ping() {
            if (terminal != null) return;
            try {
                events.heartbeat();
            } catch (RuntimeException closed) {
                finish("cancelled", null, null);
            }
        }

        private synchronized void append(String chunk) {
            if (terminal != null || chunk == null || chunk.isEmpty()) return;
            text.append(chunk);
            try {
                events.delta(chunk);
            } catch (UncheckedIOException | IllegalStateException closed) {
                finish("cancelled", null, null);
                return;
            }
            if (System.nanoTime() - lastSnapshot >= TimeUnit.SECONDS.toNanos(1)) {
                store.checkpoint(turn, text.toString());
                lastSnapshot = System.nanoTime();
            }
        }

        /** 所有退出路径都经过这里。先持久化终态，再发送唯一的终止事件并清理任务。 */
        synchronized String finish(String status, String error, AgentRuntime.Usage usage) {
            if (terminal != null) return terminal;
            if ("completed".equals(status) && text.toString().isBlank()) {
                status = "failed";
                error = "AGENT_UNAVAILABLE";
            }
            terminal = status;
            if (heartbeat != null) heartbeat.cancel(false);
            if (deadline != null) deadline.cancel(false);
            try {
                if (!"completed".equals(status)) {
                    if (subscription != null) subscription.dispose();
                    if (worker != null && worker != Thread.currentThread()) worker.interrupt();
                }
                terminal = store.finish(turn, text.toString(), status, error,
                        usage == null ? null : usage.input(), usage == null ? null : usage.output());
            } catch (RuntimeException ex) {
                terminal = "failed";
                log.error("任务 {} 保存失败，交由过期任务清理，异常 {}", turn.request(), ex.getClass().getName());
                throw AgentException.unavailable();
            } finally {
                tasks.remove(key, this);
                try {
                    events.end(terminal, error == null ? "AGENT_INTERNAL_ERROR" : error);
                } catch (RuntimeException closed) {
                    log.debug("任务 {} 的 SSE 连接已关闭", turn.request());
                }
            }
            return terminal;
        }
    }
}
