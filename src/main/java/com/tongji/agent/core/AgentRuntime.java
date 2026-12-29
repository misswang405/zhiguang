package com.tongji.agent.core;

import com.tongji.agent.entity.AgentMessage;
import java.util.List;
import java.util.function.Consumer;
import reactor.core.Disposable;

/**
 * 隔离 AgentScope 类型与业务代码。一次调用创建独立的智能体，不能把会话记忆保存在单例中。
 * 执行线程可以阻塞等待模型，取消句柄用于从另一条 HTTP 请求立即终止上游订阅。
 */
public interface AgentRuntime {
    record Usage(Integer input, Integer output) {}

    Usage run(List<AgentMessage> history, String question, Consumer<String> delta,
              Consumer<Disposable> onSubscribe);
}
