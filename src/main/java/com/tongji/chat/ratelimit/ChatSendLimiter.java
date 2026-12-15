package com.tongji.chat.ratelimit;

import com.tongji.chat.config.ChatProperties;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** 按用户独立限制发送和图片上传频率。Redis 键分别以 rl:dm:send: 和 rl:dm:upload: 开头。 */
@Component
@RequiredArgsConstructor
public class ChatSendLimiter {
    /**
     * 在一次原子操作里使用 Redis 时钟淘汰旧记录、检查额度并记录尝试。
     * 有序集合以毫秒时间为分值，用随机成员区分同毫秒请求。键的空闲过期时间等于窗口长度。
     */
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
            local redisTime = redis.call('TIME')
            local now = tonumber(redisTime[1]) * 1000 + math.floor(tonumber(redisTime[2]) / 1000)
            local window = tonumber(ARGV[1])
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - window)
            if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then return 0 end
            redis.call('ZADD', KEYS[1], now, ARGV[3])
            redis.call('PEXPIRE', KEYS[1], window)
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ChatProperties properties;

    public void reserve(long userId) {
        ChatProperties.RateLimit limit = properties.getRateLimit();
        reserve("rl:dm:send:" + userId, limit.getWindow(), limit.getPermits());
    }

    /** 仅为需要实际处理的图片占用上传额度，复用已有媒体的请求在进入这里之前已返回。 */
    public void reserveUpload(long userId) {
        ChatProperties.Media media = properties.getMedia();
        reserve("rl:dm:upload:" + userId, media.getUploadWindow(), media.getUploadPermits());
    }

    private void reserve(String key, java.time.Duration window, int permits) {
        Long allowed = redis.execute(RESERVE, List.of(key),
                Long.toString(window.toMillis()), Integer.toString(permits),
                UUID.randomUUID().toString());
        if (!Long.valueOf(1).equals(allowed)) {
            throw new BusinessException(ErrorCode.DM_RATE_LIMITED);
        }
    }
}
