package com.tongji.agent.config;

import com.tongji.agent.core.AgentFactory;
import com.tongji.agent.core.AgentRuntime;
import com.tongji.agent.core.AgentScopeRuntime;
import com.tongji.agent.exception.AgentException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 新助手与 Spring AI 使用不同的客户端类型，不注册或覆盖旧 ChatClient、ChatModel、VectorStore。 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AgentProperties.class)
public class AgentConfig {
    @Bean
    public AgentRuntime agentRuntime(AgentProperties properties) {
        if (!properties.available()) {
            // 关闭功能时不创建模型、不访问业务库。控制器仍可给前端返回明确的 503。
            return (history, question, delta, cancel) -> { throw AgentException.unavailable(); };
        }
        return new AgentScopeRuntime(new AgentFactory(properties.model()));
    }
}
