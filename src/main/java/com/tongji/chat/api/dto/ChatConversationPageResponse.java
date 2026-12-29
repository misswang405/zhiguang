package com.tongji.chat.api.dto;

import java.util.List;

/**
 * 按最近消息倒序排列的会话页。
 *
 * @param items 本页有消息的会话
 * @param nextCursor 下次请求原样传回的游标，末页为空
 */
public record ChatConversationPageResponse(
        List<ChatConversationResponse> items,
        String nextCursor
) {}
