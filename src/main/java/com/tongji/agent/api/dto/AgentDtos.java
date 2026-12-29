package com.tongji.agent.api.dto;

import com.tongji.agent.entity.AgentMessage;
import com.tongji.agent.entity.AgentSession;
import java.time.Instant;
import java.util.List;

/** 外部协议仅暴露展示所需字段，不能直接返回带有用户 ID 和内部状态的数据库实体。 */
public final class AgentDtos {
    private AgentDtos() {}

    public record ChatRequest(String sessionId, String requestId, String message) {}
    public record Page<T>(List<T> items, String nextCursor) {}
    public record Stop(String requestId, String status) {}
    public record Session(String id, String title, Instant createdAt, Instant updatedAt) {
        public static Session of(AgentSession row) {
            return new Session(Long.toString(row.getId()), row.getTitle(), row.getCreatedAt(), row.getUpdatedAt());
        }
    }
    public record Message(String id, String requestId, String role, String content, String status, Instant createdAt) {
        public static Message of(AgentMessage row) {
            return new Message(Long.toString(row.getId()), row.getRequestId(), row.getRole(), row.getContent(),
                    row.getStatus(), row.getCreatedAt());
        }
    }
}
