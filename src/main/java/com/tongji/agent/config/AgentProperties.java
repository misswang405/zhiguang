package com.tongji.agent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 新模块独立绑定 agent.*，不修改 spring.ai.* 下的模型和向量库。 */
@ConfigurationProperties("agent")
public record AgentProperties(boolean enabled, @DefaultValue Model model, @DefaultValue Memory memory,
                              @DefaultValue Stream stream, @DefaultValue RateLimit rateLimit) {
    public record Model(@DefaultValue("") String apiKey,
                        @DefaultValue("https://api.deepseek.com") String baseUrl,
                        @DefaultValue("deepseek-flash") String name,
                        @DefaultValue("0.7") double temperature, @DefaultValue("4096") int maxTokens) {
        // 避免调试日志意外打印模型密钥。
        @Override public String toString() { return "Model[name=" + name + "]"; }
    }

    public record Memory(@DefaultValue("10") int maxRounds, @DefaultValue("8000") int maxTokens) {}
    public record Stream(@DefaultValue("120") int timeoutSeconds, @DefaultValue("15") int heartbeatSeconds) {}
    public record RateLimit(@DefaultValue("true") boolean enabled, @DefaultValue("20") int requestsPerMinute) {}

    public boolean available() {
        return enabled && !model.apiKey().isBlank() && !model.name().isBlank()
                && stream.timeoutSeconds() > 0 && stream.heartbeatSeconds() > 0
                && memory.maxRounds() > 0 && memory.maxRounds() <= 100 && memory.maxTokens() > 0
                && model.maxTokens() > 0;
    }
}
