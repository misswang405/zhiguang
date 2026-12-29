package com.tongji.agent.service;

import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.exception.AgentException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** 仅对触发模型生成的请求限流，读取历史和取消任务不消耗额度。 */
@Component
@RequiredArgsConstructor
public class AgentRateLimiter {
    private final AgentProperties settings;
    private final StringRedisTemplate redis;

    // 一个 Lua 脚本完成计数和设置有效期，避免进程中途退出留下永不过期的计数器。
    private static final DefaultRedisScript<Long> COUNT = new DefaultRedisScript<>("""
            local total = redis.call('INCR', KEYS[1])
            if total == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            return total
            """, Long.class);

    public void acquire(long user) {
        if (!settings.rateLimit().enabled()) return;
        Long count;
        try {
            count = redis.execute(COUNT, List.of("zhiguang:agent:limit:" + user));
        } catch (org.springframework.dao.DataAccessException ex) {
            throw AgentException.unavailable();
        }
        if (count == null) throw AgentException.unavailable();
        if (count > settings.rateLimit().requestsPerMinute()) {
            throw new AgentException(429, "RATE_LIMITED", "请求过于频繁，请稍后再试");
        }
    }
}
