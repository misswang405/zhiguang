package com.tongji.agent.entity;

import java.time.Instant;
import lombok.Data;

/** 问题与回答各存一条，requestId 用来关联同一轮，id 决定显示顺序。 */
@Data
public class AgentMessage {
    private long id;
    private long sessionId;
    private long userId;
    private String requestId;
    private String role;
    private String content;
    private String status;
    private String modelName;
    private Instant createdAt;
}
