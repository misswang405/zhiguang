package com.tongji.chat.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** 单个成员的会话状态。双方独立维护未读数和已读位置，共享最近消息时间。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationMember {
    private Long id;
    /** 所属会话 ID。 */
    private Long conversationId;
    /** 这条成员记录对应的用户 ID。 */
    private Long userId;
    /** 对端用户 ID。 */
    private Long peerUserId;
    /** 当前用户在此会话中尚未读到的消息条数。 */
    private int unreadCount;
    /** 当前用户确认读到的最后一条消息 ID。 */
    private Long lastReadMessageId;
    /** 当前成员已读序号，0 表示尚未推进。 */
    private long lastReadSeq;
    /** 上次推进已读位置的时间。 */
    private Instant lastReadAt;
    /** 最近消息时间，空会话可为空。 */
    private Instant lastMessageAt;
    /** 成员状态，1 正常，0 删除或隐藏。 */
    private Integer status;
    private Instant createdAt;
    private Instant updatedAt;
}
