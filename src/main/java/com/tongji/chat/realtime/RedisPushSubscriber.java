package com.tongji.chat.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 通过 Redis 发布订阅传递实时通知。频道不保存离线消息，重连后由客户端通过历史接口补齐。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisPushSubscriber {
    public static final String CHANNEL = "dm:pubsub";
    private final ChatSessionRegistry sessions;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    /** 将路由用的目标用户集合与客户端可见的帧分开封装，仅新消息需要提交时间。 */
    public void publish(List<Long> recipients, String type, Object data, Instant committedAt) {
        try {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("type", type);
            frame.put("data", data);
            if (committedAt != null) {
                frame.put("committedAt", committedAt);
            }
            redis.convertAndSend(CHANNEL, json.writeValueAsString(Map.of("recipients", recipients, "frame", frame)));
        } catch (Exception failure) {
            log.warn("Chat real-time event unavailable: {}", type);
        }
    }

    public void onMessage(String message) {
        try {
            JsonNode event = json.readTree(message);
            JsonNode body = event.required("frame");
            String frame = json.writeValueAsString(body);
            boolean hasReceipt = "msg.new".equals(body.path("type").asText()) && body.hasNonNull("committedAt");
            String recipientId = body.path("data").path("receiverId").asText();
            Instant committedAt = hasReceipt ? Instant.parse(body.get("committedAt").asText()) : null;
            for (JsonNode recipient : event.required("recipients")) {
                // 同一消息会同步给发送人其他设备，只有接收方设备的回执才用于投递耗时统计。
                boolean track = hasReceipt && Long.toString(recipient.longValue()).equals(recipientId);
                sessions.sendToUser(recipient.longValue(), frame, track ? body.path("data").path("id").asText() : null, committedAt);
            }
        } catch (Exception invalid) {
            log.warn("Invalid chat real-time event");
        }
    }
}
