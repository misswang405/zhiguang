package com.tongji.chat.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.tongji.chat.mapper.MessageMapper;
import com.tongji.chat.model.ChatReplyCounts;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** 采集私信发送、连接、投递耗时与首次回复指标。指标去重和采样失败不会阻断主流程。 */
@Slf4j
@Component
public class ChatMetrics {
    private final StringRedisTemplate redis;
    private final MessageMapper messages;
    private final Counter attempted;
    private final Counter stored;
    private final Counter opened;
    private final Counter read;
    private final Counter connected;
    private final Counter reconnects;
    private final Timer delivery;
    private final AtomicReference<ChatReplyCounts> replies = new AtomicReference<>(new ChatReplyCounts(0, 0));

    public ChatMetrics(MeterRegistry registry, StringRedisTemplate redis, MessageMapper messages) {
        this.redis = redis;
        this.messages = messages;
        attempted = registry.counter("chat.send.attempts");
        stored = registry.counter("chat.send.stored");
        opened = registry.counter("chat.conversation.opened");
        read = registry.counter("chat.read.advanced");
        connected = registry.counter("chat.ws.connected");
        reconnects = registry.counter("chat.ws.reconnected");
        delivery = Timer.builder("chat.delivery.online").publishPercentiles(0.95).register(registry);
        registry.gauge("chat.first.reply.cohort", replies, value -> value.get().cohort());
        registry.gauge("chat.first.reply.completed", replies, value -> value.get().completed());
    }

    /** 按发送人、会话和客户端标识去重两天，避免把同一条消息的重试计为多次尝试。 */
    public void attempt(long userId, long conversationId, String clientId) {
        if (once("send:" + userId + ":" + conversationId + ":" + clientId, Duration.ofDays(2))) {
            attempted.increment();
        }
    }

    public void stored() { stored.increment(); }
    public void opened() { opened.increment(); }
    public void read() { read.increment(); }
    public void connected() { connected.increment(); }
    public void reconnected() { reconnects.increment(); }

    /** 只记录 0 至 60 秒内的有效样本，同一消息在五分钟内仅采集一次，减少多端重复上报。 */
    public void receive(String messageId, long millis) {
        if (millis >= 0 && millis <= 60_000 && once("seen:" + messageId, Duration.ofMinutes(5))) {
            delivery.record(millis, TimeUnit.MILLISECONDS);
        }
    }

    /** 定期统计已拥有完整 24 小时观察期的会话，查询失败时保留上一份结果。 */
    @Scheduled(initialDelay = 30_000, fixedDelay = 600_000)
    public void refreshReplyCohort() {
        try {
            ChatReplyCounts sample = messages.replyCounts();
            if (sample != null) replies.set(sample);
        } catch (RuntimeException failure) {
            log.warn("Could not refresh chat reply metrics");
        }
    }

    private boolean once(String key, Duration ttl) {
        try {
            return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent("dm:metrics:" + key, "1", ttl));
        } catch (RuntimeException unavailable) {
            // Metrics are best effort and do not affect the user's request.
            return false;
        }
    }

}
