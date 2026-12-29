package com.tongji.agent.api;

import com.tongji.agent.api.dto.AgentDtos.ChatRequest;
import com.tongji.agent.api.dto.AgentDtos.Stop;
import com.tongji.agent.service.AgentChatService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 生成和停止都需要有效 JWT。停止路径使用的是请求 UUID，与会话主键不同。 */
@RestController
@RequestMapping("/api/v1/agent")
@RequiredArgsConstructor
public class AgentChatController {
    private final AgentAccess access;
    private final AgentChatService chat;

    @ModelAttribute
    void headers(HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal Jwt jwt, @RequestBody ChatRequest body,
                             HttpServletResponse response) {
        // 提示 Nginx 立即转发已生成的片段，避免等整段回答结束后才显示。
        response.setHeader("X-Accel-Buffering", "no");
        return chat.stream(access.user(jwt), body);
    }

    @PostMapping("/tasks/{requestId}/stop")
    public Stop stop(@AuthenticationPrincipal Jwt jwt, @PathVariable String requestId) {
        return chat.stop(access.user(jwt), requestId);
    }
}
