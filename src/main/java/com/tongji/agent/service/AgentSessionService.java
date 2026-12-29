package com.tongji.agent.service;

import com.tongji.agent.api.dto.AgentDtos.*;
import com.tongji.agent.entity.AgentMessage;
import com.tongji.agent.entity.AgentSession;
import com.tongji.agent.exception.AgentException;
import com.tongji.agent.mapper.AgentMessageMapper;
import com.tongji.agent.mapper.AgentSessionMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 会话管理。游标只负责定位，访问权限始终通过 JWT 对应的用户编号检查。 */
@Service
@RequiredArgsConstructor
public class AgentSessionService {
    private final AgentSessionMapper sessions;
    private final AgentMessageMapper messages;

    @Transactional
    public Session create(long user) {
        AgentSession row = new AgentSession();
        row.setUserId(user);
        sessions.insert(row);
        return Session.of(require(user, row.getId(), false));
    }

    public AgentSession require(long user, long id, boolean lock) {
        AgentSession row = sessions.find(user, id, lock);
        if (row == null) throw new AgentException(404, "SESSION_NOT_FOUND", "会话不可用");
        return row;
    }

    public Page<Session> list(long user, int limit, String cursor) {
        checkLimit(limit, 50);
        // 使用更新时间和主键组成复合游标。两条记录同毫秒更新时也不会跳过其中一条。
        Instant time = null;
        long before = 0;
        if (cursor != null) {
            String[] pair = decode(cursor).split(":", -1);
            if (pair.length != 2) throw AgentException.invalid();
            long millis = AgentIds.id(pair[0]);
            if (millis > 253402300799999L) throw AgentException.invalid();
            time = Instant.ofEpochMilli(millis);
            before = AgentIds.id(pair[1]);
        }
        var rows = sessions.page(user, time, before, limit + 1);
        String next = null;
        if (rows.size() > limit) {
            AgentSession last = rows.get(limit - 1);
            next = encode(last.getUpdatedAt().toEpochMilli() + ":" + last.getId());
        }
        return new Page<>(rows.stream().limit(limit).map(Session::of).toList(), next);
    }

    @Transactional(readOnly = true)
    public Page<Message> history(long user, long id, int limit, String cursor) {
        checkLimit(limit, 100);
        require(user, id, false);
        Long before = cursor == null ? null : AgentIds.id(decode(cursor));
        var rows = new ArrayList<AgentMessage>(messages.page(user, id, before, limit + 1));
        String next = null;
        if (rows.size() > limit) {
            rows.removeLast();
            next = encode(Long.toString(rows.getLast().getId()));
        }
        // SQL 倒序取最新一页，返回前再翻转成从上往下的阅读顺序。
        Collections.reverse(rows);
        return new Page<>(rows.stream().map(Message::of).toList(), next);
    }

    @Transactional
    public void delete(long user, long id) {
        require(user, id, true);
        if (messages.busy(user, id)) throw AgentException.busy();
        sessions.remove(user, id);
    }

    private void checkLimit(int value, int max) {
        if (value < 1 || value > max) throw AgentException.invalid();
    }

    private String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.US_ASCII));
    }

    private String decode(String cursor) {
        if (cursor.length() > 80) throw AgentException.invalid();
        try {
            return new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII);
        } catch (IllegalArgumentException ex) {
            throw AgentException.invalid();
        }
    }
}
