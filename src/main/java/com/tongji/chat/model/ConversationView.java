package com.tongji.chat.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** 以当前成员为视角，联查对端资料、双方已读位置和最近消息得到的只读结果。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationView {
    /** 所属会话 ID。 */
    private Long conversationId;
    /** 对端用户 ID。 */
    private Long peerUserId;
    private String nickname;
    private String avatar;
    private String zgId;
    /** 当前用户在此会话中尚未读到的消息条数。 */
    private int unreadCount;
    /** 当前用户确认读到的最后一条消息 ID。 */
    private Long lastReadMessageId;
    /** 当前成员已读序号，0 表示尚未推进。 */
    private long lastReadSeq;
    /** 对端已读位置对应的消息 ID。 */
    private Long peerLastReadMessageId;
    /** 对端已读序号，用于判断已发消息是否被读到。 */
    private long peerLastReadSeq;
    /** 当前会话最后一条消息的 ID。 */
    private Long lastMessageId;
    /** 最近一条消息的发送人 ID。 */
    private Long lastSenderId;
    /** 最近一条消息的类型。 */
    private String lastType;
    /** 会话列表摘要，图片使用占位文字。 */
    private String preview;
    /** 最近消息时间，空会话可为空。 */
    private Instant lastMessageAt;
}
