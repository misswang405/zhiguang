package com.tongji.chat.api.dto;

/**
 * 服务端确认的已读进度，可能领先于迟到的客户端回执。
 *
 * @param lastReadMessageId 当前用户确认读到的最后一条消息 ID
 * @param lastReadSequence 当前用户已读位置对应的会话内序号
 * @param unreadCount 当前用户在此会话中尚未读到的消息条数
 * @param totalUnread 所有有效会话剩余未读消息总数
 */
public record ChatReadResponse(
        String lastReadMessageId,
        String lastReadSequence,
        int unreadCount,
        long totalUnread
) {}
