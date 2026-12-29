package com.tongji.agent.service;

import com.tongji.agent.entity.AgentMessage;
import com.tongji.agent.exception.AgentException;
import com.tongji.agent.mapper.AgentMessageMapper;
import com.tongji.agent.mapper.AgentSessionMapper;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 把事务边界放在独立 Spring Bean 中，确保事务代理生效。
 * 这里只做短暂的读写，决不在等待模型返回的几秒到几分钟里占用数据库连接。
 */
@Service
@RequiredArgsConstructor
public class AgentTurnStore {
    public record Turn(long user, long session, String request, String question, long questionId, long answerId) {}
    private final AgentSessionService service;
    private final AgentSessionMapper sessions;
    private final AgentMessageMapper messages;

    @Transactional
    public Turn begin(long user, long session, String request, String text, String model) {
        service.require(user, session, true);
        checkDuplicate(user, session, request, text);
        if (messages.busy(user, session)) throw AgentException.busy();
        boolean first = messages.page(user, session, null, 1).isEmpty();
        AgentMessage question = row(user, session, request, "user", text, "completed");
        AgentMessage answer = row(user, session, request, "assistant", "", "running");
        answer.setModelName(model);
        messages.insert(question);
        messages.insert(answer);
        String title = text.replaceAll("\\R+", " ");
        sessions.touch(user, session, first ? title.substring(0, title.offsetByCodePoints(0,
                Math.min(30, title.codePointCount(0, title.length())))) : null);
        return new Turn(user, session, request, text, question.getId(), answer.getId());
    }

    private AgentMessage row(long user, long session, String request, String role, String text, String status) {
        AgentMessage row = new AgentMessage();
        row.setUserId(user);
        row.setSessionId(session);
        row.setRequestId(request);
        row.setRole(role);
        row.setContent(text);
        row.setStatus(status);
        return row;
    }

    /** 同一编号的原请求可恢复历史，换了问题或会话则必须更换编号。 */
    public void checkDuplicate(long user, long session, String request, String text) {
        AgentMessage old = messages.byRequest(user, request, "user");
        if (old == null) return;
        if (old.getSessionId() == session && old.getContent().equals(text)) {
            throw new AgentException(409, "DUPLICATE_REQUEST", "请求已受理，请查看历史");
        }
        throw conflict();
    }

    public AgentException conflict() {
        return new AgentException(409, "REQUEST_ID_CONFLICT", "请求编号已使用");
    }

    public AgentMessage answer(long user, String request) {
        AgentMessage answer = messages.byRequest(user, request, "assistant");
        if (answer == null) throw new AgentException(404, "TASK_NOT_FOUND", "找不到本次回答");
        return answer;
    }

    /** 按时间间隔写入快照，减少逐字更新 MySQL 的负担。 */
    public void checkpoint(Turn turn, String content) {
        messages.save(turn.user(), turn.request(), content, "running", null, null, null);
    }

    @Transactional
    public String finish(Turn turn, String content, String status, String error, Integer input, Integer output) {
        // 与 begin/delete 按相同顺序先锁会话，再更新消息，避免互相等待。
        service.require(turn.user(), turn.session(), true);
        if (messages.save(turn.user(), turn.request(), content, status, error, input, output) == 0) {
            return answer(turn.user(), turn.request()).getStatus();
        }
        sessions.touch(turn.user(), turn.session(), null);
        return status;
    }

    public void expire(Instant before) {
        messages.expire(before);
    }
}
