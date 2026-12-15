package com.tongji.chat.api.dto;

import java.util.List;

/**
 * 历史与增量查询共用的消息页。
 *
 * @param items 按会话内序号升序排列的消息
 * @param hasMore 当前查询方向是否还有数据
 * @param nextBeforeMessageId 继续向前查询时使用的最早消息 ID
 * @param nextAfterMessageId 继续向后查询时使用的最新消息 ID
 */
public record ChatMessagePageResponse(
        List<ChatMessageResponse> items,
        boolean hasMore,
        String nextBeforeMessageId,
        String nextAfterMessageId
) {}
