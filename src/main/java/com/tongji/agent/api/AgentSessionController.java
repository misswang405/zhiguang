package com.tongji.agent.api;

import com.tongji.agent.api.dto.AgentDtos.*;
import com.tongji.agent.service.AgentIds;
import com.tongji.agent.service.AgentSessionService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** 管理 AI 会话，与 /api/v1/chat 下的用户私信相互独立。 */
@RestController
@RequestMapping("/api/v1/agent/sessions")
@RequiredArgsConstructor
public class AgentSessionController {
    private final AgentAccess access;
    private final AgentSessionService service;

    @ModelAttribute
    void headers(HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
    }

    /** 用户首次发送时才创建会话。空会话不会出现在历史列表。 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Session create(@AuthenticationPrincipal Jwt jwt) {
        return service.create(access.user(jwt));
    }

    @GetMapping
    public Page<Session> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "20") int limit,
                              @RequestParam(required = false) String cursor) {
        return service.list(access.user(jwt), limit, cursor);
    }

    /** 第一页包含最新消息，下一页游标指向更早的消息。 */
    @GetMapping("/{sessionId}/messages")
    public Page<Message> history(@AuthenticationPrincipal Jwt jwt, @PathVariable String sessionId,
                                 @RequestParam(defaultValue = "30") int limit,
                                 @RequestParam(required = false) String cursor) {
        return service.history(access.user(jwt), AgentIds.id(sessionId), limit, cursor);
    }

    @DeleteMapping("/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable String sessionId) {
        service.delete(access.user(jwt), AgentIds.id(sessionId));
    }
}
