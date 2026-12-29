package com.tongji.chat.event;

import java.time.Instant;

/**
 * 消息落库事件，仅携带定位和统计所需的字段。
 *
 * @param conversationId 所属会话 ID
 * @param messageId 已保存的消息 ID
 * @param senderId 发送人 ID
 * @param receiverId 接收人 ID
 * @param createdAt 创建时间
 */
public record DmMessageCreatedEvent(Long conversationId, Long messageId, Long senderId, Long receiverId,
                                    Instant createdAt) {}
