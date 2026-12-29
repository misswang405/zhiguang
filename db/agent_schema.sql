-- 知光 AI 第一期。仅在目标库执行一次；不修改帖子、私信或 Spring AI 索引。
-- 使用毫秒精度，并让 JDBC 连接和 MySQL 会话使用一致时区。
CREATE TABLE IF NOT EXISTS agent_session (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '会话 ID，接口序列化为字符串',
    user_id BIGINT NOT NULL COMMENT '已认证用户 ID',
    title VARCHAR(120) NOT NULL DEFAULT '新对话',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    deleted_at DATETIME(3) NULL COMMENT '非空表示已从历史中删除',
    PRIMARY KEY (id),
    KEY idx_agent_session_history (user_id, deleted_at, updated_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知光 AI 会话';

CREATE TABLE IF NOT EXISTS agent_message (
    id BIGINT NOT NULL AUTO_INCREMENT,
    session_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    request_id CHAR(36) NOT NULL COMMENT '同一轮的问题和回答共享 UUID v4',
    role VARCHAR(16) NOT NULL COMMENT 'user 或 assistant',
    content MEDIUMTEXT NOT NULL,
    status VARCHAR(16) NOT NULL COMMENT 'running/completed/cancelled/failed',
    model_name VARCHAR(100) NULL,
    input_tokens INT NULL COMMENT '供应商未返回时为 NULL',
    output_tokens INT NULL,
    error_code VARCHAR(64) NULL,
    sources_json JSON NULL COMMENT '预留引用来源，第一期不写入',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_agent_request_role (user_id, request_id, role),
    KEY idx_agent_message_page (session_id, user_id, id),
    KEY idx_agent_message_running (status, updated_at),
    CONSTRAINT fk_agent_message_session FOREIGN KEY (session_id) REFERENCES agent_session(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知光 AI 消息';
