package com.tongji.chat.realtime;

import com.tongji.chat.api.dto.ChatWsTicketResponse;
import com.tongji.chat.config.ChatProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** 以 dm:ws:ticket: 为键前缀保存短期随机票据。值包含用户 ID 和原登录授权的截止时间。 */
@Component
@RequiredArgsConstructor
public class WsTicketStore {
    private static final String PREFIX = "dm:ws:ticket:";
    private final StringRedisTemplate redis;
    private final ChatProperties properties;

    /** 按配置、60 秒上限和剩余授权时间计算票据寿命。握手成功不会延长登录授权。 */
    public ChatWsTicketResponse issue(long userId, Instant expiresAt) {
        long seconds = Math.min(Math.min(60, properties.getWs().getTicketTtl().toSeconds()),
                Math.max(1, Duration.between(Instant.now(), expiresAt).toSeconds()));
        String ticket = UUID.randomUUID().toString();
        redis.opsForValue().set(PREFIX + ticket, userId + ":" + expiresAt.toEpochMilli(), Duration.ofSeconds(seconds));
        return new ChatWsTicketResponse(ticket, (int) seconds, properties.getWs().getPath());
    }

    public Grant consume(String ticket) {
        if (ticket == null || !ticket.matches("[0-9a-f-]{36}")) {
            return null;
        }
        // 原子读取并删除，保证并发握手中只有一个请求能取得票据。随后再判断原授权是否过期。
        String value = redis.opsForValue().getAndDelete(PREFIX + ticket);
        if (value == null) {
            return null;
        }
        String[] fields = value.split(":");
        Grant grant = new Grant(Long.parseLong(fields[0]), Instant.ofEpochMilli(Long.parseLong(fields[1])));
        return grant.expiresAt().isAfter(Instant.now()) ? grant : null;
    }

    public record Grant(long userId, Instant expiresAt) {}
}
