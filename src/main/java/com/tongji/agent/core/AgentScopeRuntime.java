package com.tongji.agent.core;

import com.tongji.agent.entity.AgentMessage;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.UserMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import reactor.core.Disposable;
import reactor.core.scheduler.Schedulers;

/** 把数据库消息转换成 AgentScope 消息，并将 SDK 事件转换为页面需要的正文增量。 */
@RequiredArgsConstructor
public final class AgentScopeRuntime implements AgentRuntime {
    private final AgentFactory factory;

    @Override
    public Usage run(List<AgentMessage> history, String question, Consumer<String> delta,
                     Consumer<Disposable> onSubscribe) {
        List<Msg> input = new ArrayList<>(history.size() + 1);
        for (AgentMessage item : history) {
            // 保持原始角色，绝不能把用户输入拼进系统提示词。
            if ("user".equals(item.getRole())) {
                input.add(new UserMessage(item.getContent()));
            } else if ("assistant".equals(item.getRole())) {
                input.add(Msg.builderForRole(MsgRole.ASSISTANT).name("Zhiguang")
                        .textContent(item.getContent()).build());
            }
        }
        input.add(new UserMessage(question));

        var usage = new AtomicReference<Usage>();
        try (var agent = factory.create()) {
            // 每轮只订阅一次。外部停止请求可以在流尚未结束时取消上游。
            // publishOn 将可能阻塞的 SSE 写入和 MySQL 快照移出网络事件线程。
            agent.streamEvents(input)
                    .publishOn(Schedulers.boundedElastic(), 8)
                    .doOnSubscribe(subscription -> onSubscribe.accept(subscription::cancel))
                    .doOnNext(event -> {
                        if (event instanceof TextBlockDeltaEvent text) {
                            delta.accept(text.getDelta());
                        } else if (event instanceof AgentResultEvent result && result.getResult() != null) {
                            // 最终事件可能包含全部文字，不重复追加，否则页面会出现两份回答。
                            var tokens = result.getResult().getChatUsage();
                            if (tokens != null) {
                                usage.set(new Usage(Math.toIntExact(tokens.getInputTokens()),
                                        Math.toIntExact(tokens.getOutputTokens())));
                            }
                        }
                        // 其余事件（包括模型思考片段）均不对外暴露。
                    })
                    .blockLast();
        }
        return usage.get();
    }
}
