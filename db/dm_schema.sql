-- 私信（DM）模块建表脚本
-- 说明：
-- - id 均由业务层雪花算法生成（非自增）；
-- - dm_conversation 以规范化用户对（小 ID 在前）保证两人唯一会话；
-- - dm_conversation_member 单聊两人各一行，维护各自未读/已读位点与列表排序时间；
-- - dm_message 按会话内 seq 排序和分页，雪花 ID 仅用于定位。

-- 每对用户共用一个会话。写入前按 ID 排序，复合唯一键阻止双方同时发起时重复建会话。
CREATE TABLE IF NOT EXISTS dm_conversation (
    id BIGINT UNSIGNED NOT NULL COMMENT '会话ID（雪花）',
    user_low_id BIGINT UNSIGNED NOT NULL COMMENT '较小的用户ID',
    user_high_id BIGINT UNSIGNED NOT NULL COMMENT '较大的用户ID',
    last_message_seq BIGINT UNSIGNED NOT NULL DEFAULT 0,
    last_message_id BIGINT UNSIGNED NULL COMMENT '最后一条消息ID',
    last_message_at DATETIME(3) NULL COMMENT '最后一条消息时间',
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pair (user_low_id, user_high_id),
    KEY idx_last_msg_at (last_message_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 每个会话为双方各建一行，已读进度和未读数独立维护。列表索引先过滤用户和状态，再按时间及会话 ID 翻页。
CREATE TABLE IF NOT EXISTS dm_conversation_member (
    id BIGINT UNSIGNED NOT NULL,
    conversation_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    peer_user_id BIGINT UNSIGNED NOT NULL COMMENT '对端用户ID（单聊冗余）',
    unread_count INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '本会话未读数',
    last_read_message_id BIGINT UNSIGNED NULL COMMENT '已读到的消息ID',
    last_read_seq BIGINT UNSIGNED NOT NULL DEFAULT 0,
    last_read_at DATETIME(3) NULL,
    last_message_at DATETIME(3) NULL COMMENT '冗余，用于按用户维度排序',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1正常 0删除/隐藏',
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_conv_user (conversation_id, user_id),
    UNIQUE KEY uk_user_peer (user_id, peer_user_id),
    KEY idx_user_last (user_id, status, last_message_at, conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 客户端标识用于发送去重，会话内序号用于排列消息。接收人和序号的组合索引支持按区间扣减未读。
CREATE TABLE IF NOT EXISTS dm_message (
    id BIGINT UNSIGNED NOT NULL COMMENT '消息ID（雪花，单调递增）',
    conversation_id BIGINT UNSIGNED NOT NULL,
    seq BIGINT UNSIGNED NOT NULL,
    sender_id BIGINT UNSIGNED NOT NULL,
    receiver_id BIGINT UNSIGNED NOT NULL,
    client_msg_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '客户端幂等ID',
    msg_type VARCHAR(16) NOT NULL DEFAULT 'text' COMMENT 'text/image',
    content TEXT NULL COMMENT '文本内容',
    media_id BIGINT UNSIGNED NULL,
    payload JSON NULL COMMENT '扩展信息（宽高、大小、缩略图等）',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1正常 2撤回',
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_client (conversation_id, sender_id, client_msg_id),
    UNIQUE KEY uk_conversation_seq (conversation_id, seq),
    KEY idx_receiver_seq (conversation_id, receiver_id, seq),
    KEY idx_first_message_at (seq, created_at, conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;


-- 仅显式禁用的账号会触发收发限制，未配置的账号不计入禁用数。
CREATE TABLE IF NOT EXISTS dm_account_access (
    user_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 上传人索引支持待发送额度检查，过期时间索引供清理任务定位临时对象。已绑定媒体不设置过期时间。
CREATE TABLE IF NOT EXISTS dm_media (
    id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    conversation_id BIGINT UNSIGNED NOT NULL,
    uploader_id BIGINT UNSIGNED NOT NULL,
    client_msg_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    fingerprint CHAR(64) NOT NULL,
    object_key VARCHAR(255) NOT NULL,
    thumbnail_key VARCHAR(255) NOT NULL,
    content_type VARCHAR(32) NOT NULL,
    size_bytes BIGINT UNSIGNED NOT NULL,
    width INT UNSIGNED NOT NULL,
    height INT UNSIGNED NOT NULL,
    state VARCHAR(16) NOT NULL,
    expires_at DATETIME(3) NULL,
    UNIQUE KEY uk_media_client (conversation_id, uploader_id, client_msg_id),
    KEY idx_media_pending (uploader_id, state, expires_at),
    KEY idx_media_expiry (expires_at, state)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
