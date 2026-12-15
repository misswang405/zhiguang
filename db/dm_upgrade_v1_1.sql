-- MySQL 8，旧三表已存在时执行一次。执行前停止私信写入并备份。
-- 若已有图片记录，先迁移公共图片到私有存储再开放读取。禁止直接复用历史公共 URL。
ALTER TABLE dm_conversation ADD COLUMN last_message_seq BIGINT UNSIGNED NOT NULL DEFAULT 0;
ALTER TABLE dm_conversation_member ADD COLUMN last_read_seq BIGINT UNSIGNED NOT NULL DEFAULT 0;
ALTER TABLE dm_message ADD COLUMN seq BIGINT UNSIGNED NULL, ADD COLUMN media_id BIGINT UNSIGNED NULL;
-- 同一会话的旧消息在临时表中连续排列，最早一条的序号从 1 起算。
CREATE TEMPORARY TABLE dm_upgrade_message_order (
    ordinal BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    message_id BIGINT UNSIGNED NOT NULL UNIQUE,
    conversation_id BIGINT UNSIGNED NOT NULL,
    KEY idx_upgrade_conversation (conversation_id, ordinal)
) ENGINE=InnoDB;
-- 临时排序依赖连续自增值。保存当前连接的步长，生成顺序号后再恢复。
SET @dm_original_increment = @@session.auto_increment_increment;
SET SESSION auto_increment_increment = 1;
INSERT INTO dm_upgrade_message_order (message_id, conversation_id)
SELECT id, conversation_id FROM dm_message ORDER BY conversation_id, id;
SET SESSION auto_increment_increment = @dm_original_increment;
CREATE TEMPORARY TABLE dm_upgrade_first_message (
    conversation_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    first_ordinal BIGINT UNSIGNED NOT NULL
) ENGINE=InnoDB;
INSERT INTO dm_upgrade_first_message (conversation_id, first_ordinal)
SELECT conversation_id, MIN(ordinal) FROM dm_upgrade_message_order GROUP BY conversation_id;
-- 减去每个会话的首行编号再加一，将全表顺序换算成从 1 开始的会话内序号。
UPDATE dm_message m
JOIN dm_upgrade_message_order o ON o.message_id = m.id
JOIN dm_upgrade_first_message f ON f.conversation_id = m.conversation_id
SET m.seq = o.ordinal - f.first_ordinal + 1;
DROP TEMPORARY TABLE dm_upgrade_first_message, dm_upgrade_message_order;
ALTER TABLE dm_message
    MODIFY COLUMN seq BIGINT UNSIGNED NOT NULL,
    MODIFY COLUMN client_msg_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    ADD UNIQUE KEY uk_conversation_seq (conversation_id, seq),
    ADD KEY idx_receiver_seq (conversation_id, receiver_id, seq),
    ADD KEY idx_first_message_at (seq, created_at, conversation_id);
-- 以回填后的最大序号重建最后一条消息及其时间，空会话的最大序号为 0。
UPDATE dm_conversation c
LEFT JOIN (SELECT conversation_id, MAX(seq) AS seq FROM dm_message GROUP BY conversation_id) x ON x.conversation_id = c.id
LEFT JOIN dm_message m ON m.conversation_id = c.id AND m.seq = x.seq
SET c.last_message_id = m.id, c.last_message_seq = COALESCE(m.seq, 0), c.last_message_at = m.created_at;
-- 根据旧已读消息定位序号，未读只统计此后发送给该成员的消息。
UPDATE dm_conversation_member member
JOIN dm_conversation c ON c.id = member.conversation_id
LEFT JOIN dm_message seen ON seen.id = member.last_read_message_id AND seen.conversation_id = c.id
SET member.last_message_at = c.last_message_at, member.last_read_message_id = seen.id, member.last_read_seq = COALESCE(seen.seq, 0),
    member.unread_count = (SELECT COUNT(*) FROM dm_message m
        WHERE m.conversation_id = c.id AND m.receiver_id = member.user_id AND m.seq > COALESCE(seen.seq, 0));

CREATE TABLE IF NOT EXISTS dm_account_access (
    user_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 此处仅创建媒体表。旧图片文件和消息关联需按同目录 dm_media_migration.md 单独迁移。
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
