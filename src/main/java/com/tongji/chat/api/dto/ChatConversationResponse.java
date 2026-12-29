package com.tongji.chat.api.dto;

/**
 * 单聊详情。双方各自维护已读进度，消息标识与序号按字符串传输。
 *
 * @param id 会话 ID
 * @param peer 对端用户资料
 * @param unreadCount 当前用户在此会话中尚未读到的消息条数
 * @param lastReadMessageId 当前用户确认读到的最后一条消息 ID
 * @param lastReadSequence 当前用户已读位置对应的会话内序号
 * @param peerLastReadMessageId 对端已读位置对应的消息 ID
 * @param peerLastReadSequence 对端确认读到的会话内序号，用于展示已读状态
 * @param lastMessage 最近消息摘要，新建空会话没有摘要
 * @param lastMessageAt 最近消息时间，空会话可为空
 */
public record ChatConversationResponse(
        String id,
        ChatPeerResponse peer,
        int unreadCount,
        String lastReadMessageId,
        String lastReadSequence,
        String peerLastReadMessageId,
        String peerLastReadSequence,
        ChatLastMessageResponse lastMessage,
        java.time.Instant lastMessageAt
) {}
