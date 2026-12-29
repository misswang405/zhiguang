package com.tongji.agent.service;

import com.tongji.agent.api.dto.AgentDtos.ChatRequest;
import com.tongji.agent.api.dto.AgentDtos.Stop;
import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.exception.AgentException;
import com.tongji.agent.task.AgentTaskManager;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 串联输入校验、幂等、限流与任务生命周期。返回 emitter 前的异常仍能使用普通 HTTP 状态码。 */
@Service
@RequiredArgsConstructor
public class AgentChatService {
    private final AgentProperties config;
    private final AgentSessionService sessions;
    private final AgentTurnStore turns;
    private final AgentRateLimiter limiter;
    private final AgentTaskManager tasks;

    public SseEmitter stream(long user, ChatRequest body) {
        long session = AgentIds.id(body.sessionId());
        String request = AgentIds.request(body.requestId());
        String text = AgentIds.question(body.message());
        sessions.require(user, session, false);
        // 先识别已受理的请求，避免客户端偶发重发被错误地提示为限流。
        turns.checkDuplicate(user, session, request, text);
        limiter.acquire(user);
        AgentTurnStore.Turn turn;
        try {
            turn = turns.begin(user, session, request, text, config.model().name());
        } catch (DuplicateKeyException ex) {
            // 不同会话可能在同一时刻提交相同 UUID。唯一索引兜底，事务回滚后再查真实归属。
            turns.checkDuplicate(user, session, request, text);
            throw turns.conflict();
        }
        return tasks.launch(turn);
    }

    public Stop stop(long user, String rawRequest) {
        return tasks.stop(user, AgentIds.request(rawRequest));
    }
}
