package com.tongji.chat.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tongji.chat.metrics.ChatMetrics;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.time.Instant;
import java.util.Map;

/** 处理连接建立、心跳和传输异常。业务消息通过 HTTP 提交，WebSocket 负责实时通知。 */
@Component
@RequiredArgsConstructor
public class ChatWebSocketHandler extends TextWebSocketHandler {
    private final ChatSessionRegistry sessions;
    private final ObjectMapper json;
    private final ChatMetrics metrics;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        WsTicketStore.Grant grant = (WsTicketStore.Grant) session.getAttributes().get(ChatHandshakeInterceptor.GRANT);
        session.setTextMessageSizeLimit(1024);
        sessions.register(grant, session);
        metrics.connected();
        reply(session, "connected", Map.of("userId", Long.toString(grant.userId()), "serverTime", Instant.now()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        try {
            JsonNode frame = json.readTree(message.getPayload());
            if (frame != null && "ping".equals(frame.path("type").asText())) {
                sessions.touch(session.getId());
                reply(session, "pong", Map.of("serverTime", Instant.now()));
                JsonNode data = frame.path("data");
                if (data.path("reconnected").asBoolean()) sessions.recordReconnect(session.getId());
                // 客户端随心跳携带最多十条投递样本。这些时间仅用于指标，不代表用户已读。
                JsonNode observed = data.path("observed");
                if (observed.isArray() && observed.size() <= 10) {
                    for (JsonNode observation : observed) {
                        long epochMillis = observation.path("receivedAt").asLong(-1);
                        if (epochMillis > 0) sessions.observe(session.getId(), observation.path("id").asText(), Instant.ofEpochMilli(epochMillis));
                    }
                }
                return;
            }
        } catch (JsonProcessingException ignored) {
            // Invalid frames receive the same protocol error.
        }
        reply(session, "error", Map.of("code", "DM_WS_BAD_FRAME", "message", "只支持心跳帧"));
    }

    private void reply(WebSocketSession session, String type, Object data) throws JsonProcessingException {
        sessions.send(session.getId(), json.writeValueAsString(Map.of("type", type, "data", data)));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error) throws Exception {
        sessions.remove(session.getId());
        session.close(CloseStatus.SERVER_ERROR);
    }
}
