package com.tongji.agent.core;

import com.tongji.agent.config.AgentProperties;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.extensions.model.openai.OpenAIChatModel;

/**
 * DeepSeek 提供兼容 OpenAI 的对话接口。这里使用的是 AgentScope 的协议适配器，
 * 请求地址、密钥和模型名称取自 agent.model，不会转交给原有 Spring AI 的 OpenAI 客户端。
 */
public final class AgentFactory {
    private final OpenAIChatModel model;

    public AgentFactory(AgentProperties.Model settings) {
        model = OpenAIChatModel.builder()
                .apiKey(settings.apiKey())
                .baseUrl(settings.baseUrl())
                .modelName(settings.name())
                .stream(true)
                .generateOptions(GenerateOptions.builder()
                        .temperature(settings.temperature())
                        .maxTokens(settings.maxTokens())
                        .build())
                .build();
    }

    /** 仅共享模型客户端。每次都创建新智能体，由业务层显式传入本会话历史。 */
    public ReActAgent create() {
        return ReActAgent.builder()
                .name("Zhiguang")
                .sysPrompt(AgentPrompt.SYSTEM)
                .model(model)
                // AgentScope 2.0.5 要求正整数，将智能体重试上限设为允许的最小值。
                .maxRetries(1)
                .build();
    }
}
