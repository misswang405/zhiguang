package com.tongji.agent.api;

import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.exception.AgentException;
import com.tongji.auth.token.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** 在请求线程取出已校验的身份。异步执行只传用户编号，不依赖线程本地的安全上下文。 */
@Component
@RequiredArgsConstructor
public class AgentAccess {
    private final JwtService tokens;
    private final AgentProperties config;

    public long user(Jwt jwt) {
        if (jwt == null) throw new AgentException(401, "UNAUTHORIZED", "请重新登录");
        long user = tokens.extractUserId(jwt);
        if (!config.available()) throw AgentException.unavailable();
        return user;
    }
}
