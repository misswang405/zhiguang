package com.tongji.agent;

import com.tongji.agent.api.AgentAccess;
import com.tongji.agent.config.AgentConfig;
import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.core.AgentRuntime;
import com.tongji.agent.core.AgentScopeRuntime;
import com.tongji.agent.exception.AgentException;
import com.tongji.agent.service.AgentRateLimiter;
import com.tongji.auth.token.JwtService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 配置与配额测试只启动新模块的配置类，不需要 MySQL、Redis 或外部网络。 */
class AgentConfigTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(AgentConfig.class);

    /** 加载工程原有 LlmConfig，确认其限定名称的模型和 AgentScope 可以共用同一个 Spring 容器。 */
    @Test
    void existingSpringAiClientCoexistsWithAgentScope() {
        var original = mock(org.springframework.ai.chat.model.ChatModel.class);
        context.withUserConfiguration(com.tongji.llm.LlmConfig.class)
                .withBean("deepSeekChatModel", org.springframework.ai.chat.model.ChatModel.class, () -> original)
                .withPropertyValues("agent.enabled=true", "agent.model.api-key=test-only")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasSingleBean(org.springframework.ai.chat.client.ChatClient.class);
                    assertThat(ctx.getBean(org.springframework.ai.chat.model.ChatModel.class)).isSameAs(original);
                    assertThat(ctx.getBean(AgentRuntime.class)).isInstanceOf(AgentScopeRuntime.class);
                });
    }

    @Test
    void disabledByDefaultAndNoKeyNeeded() {
        context.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            var properties = ctx.getBean(AgentProperties.class);
            assertThat(properties.available()).isFalse();
            var jwt = mock(Jwt.class);
            var access = new AgentAccess(mock(JwtService.class), properties);
            assertThatThrownBy(() -> access.user(jwt)).isInstanceOfSatisfying(AgentException.class,
                    ex -> assertThat(ex.status()).isEqualTo(503));
            assertThatThrownBy(() -> access.user(null)).isInstanceOfSatisfying(AgentException.class,
                    ex -> assertThat(ex.status()).isEqualTo(401));
        });
    }

    @Test
    void onlyTheNewRuntimeIsRegisteredAndTheQuotaIsScopedToUser() {
        context.withPropertyValues("agent.enabled=true", "agent.model.api-key=test-only",
                "agent.rate-limit.requests-per-minute=1").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(AgentRuntime.class)).isInstanceOf(AgentScopeRuntime.class);
            assertThat(ctx.getBeansOfType(org.springframework.ai.chat.model.ChatModel.class)).isEmpty();
            var template = mock(StringRedisTemplate.class);
            when(template.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                    eq(List.of("zhiguang:agent:limit:123")))).thenReturn(1L, 2L);
            var limiter = new AgentRateLimiter(ctx.getBean(AgentProperties.class), template);
            limiter.acquire(123);
            assertThatThrownBy(() -> limiter.acquire(123)).isInstanceOfSatisfying(AgentException.class,
                    ex -> assertThat(ex.status()).isEqualTo(429));
        });
    }
}
