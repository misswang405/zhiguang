package com.tongji.agent.entity;

import java.time.Instant;
import lombok.Data;

/** 会话行。主键由数据库写回，接口层另外映射 ID，避免浏览器丢失长整型精度。 */
@Data
public class AgentSession {
    private long id;
    private long userId;
    private String title;
    private Instant createdAt;
    private Instant updatedAt;
}
