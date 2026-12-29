package com.tongji.agent.memory;

import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.entity.AgentMessage;
import com.tongji.agent.mapper.AgentMessageMapper;
import com.tongji.agent.service.AgentTurnStore.Turn;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 历史页面保留所有记录，模型只看本会话最近、完整、预算内的问答。 */
@Service
@RequiredArgsConstructor
public class AgentMemoryService {
    private final AgentMessageMapper messages;
    private final AgentProperties properties;

    public List<AgentMessage> load(Turn turn) {
        var memory = properties.memory();
        var rows = messages.context(turn.user(), turn.session(), memory.maxRounds() * 2);
        var result = new ArrayDeque<AgentMessage>();
        int remaining = memory.maxTokens();
        for (int i = 0; i + 1 < rows.size(); i += 2) {
            var answer = rows.get(i);
            var question = rows.get(i + 1);
            if (!"assistant".equals(answer.getRole()) || !"user".equals(question.getRole())
                    || !answer.getRequestId().equals(question.getRequestId())) break;
            // 不依赖特定厂商分词器。用 UTF-8 字节数加角色开销保守估算，仅控制历史部分。
            int cost = bytes(answer) + bytes(question) + 16;
            if (cost > remaining) break;
            remaining -= cost;
            result.addFirst(answer);
            result.addFirst(question);
        }
        return List.copyOf(result);
    }

    private int bytes(AgentMessage message) {
        return message.getContent().getBytes(StandardCharsets.UTF_8).length;
    }
}
