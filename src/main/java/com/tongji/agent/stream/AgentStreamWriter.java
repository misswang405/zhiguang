package com.tongji.agent.stream;

import com.tongji.agent.service.AgentTurnStore.Turn;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 只输出接口约定的四类事件。交给 Jackson 处理正文换行、引号和多字节中文。 */
public class AgentStreamWriter {
    private final SseEmitter emitter;

    public AgentStreamWriter(SseEmitter emitter) {
        this.emitter = emitter;
    }

    public void start(Turn turn) {
        send("start", Map.of("sessionId", Long.toString(turn.session()), "requestId", turn.request(),
                "userMessageId", Long.toString(turn.questionId()), "messageId", Long.toString(turn.answerId())));
    }

    public void delta(String text) {
        send("delta", Map.of("text", text));
    }

    public void heartbeat() {
        write(SseEmitter.event().comment("ping"));
    }

    public void end(String status, String error) {
        try {
            if ("failed".equals(status)) {
                send("error", Map.of("code", error, "retryable", true,
                        "message", "AGENT_TIMEOUT".equals(error) ? "回答超时，请重试" : "回答中断，请重试"));
            } else {
                send("done", Map.of("status", status));
            }
        } finally {
            emitter.complete();
        }
    }

    private void send(String name, Object data) {
        write(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
    }

    private void write(SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
