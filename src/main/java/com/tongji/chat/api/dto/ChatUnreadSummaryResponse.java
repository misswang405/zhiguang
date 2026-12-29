package com.tongji.chat.api.dto;

/**
 * 当前用户的私信角标统计。
 *
 * @param total 未读消息总条数
 * @param conversations 至少有一条未读消息的会话数
 */
public record ChatUnreadSummaryResponse(
        long total,
        long conversations
) {}
