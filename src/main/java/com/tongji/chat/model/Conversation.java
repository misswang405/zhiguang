package com.tongji.chat.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** 双方共享的单聊记录。按用户 ID 固定顺序保存，保证一对用户只有一个会话。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Conversation {
    private Long id;
    /** 双方 ID 中较小的一个。 */
    private Long userLowId;
    /** 双方 ID 中较大的一个。 */
    private Long userHighId;
    /** 当前会话最后一条消息的 ID。 */
    private Long lastMessageId;
    /** 会话已分配的最大消息序号，空会话为 0。 */
    private long lastMessageSeq;
    /** 最近消息时间，空会话可为空。 */
    private Instant lastMessageAt;
    private Instant createdAt;
    private Instant updatedAt;
}
