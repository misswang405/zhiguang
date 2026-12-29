package com.tongji.chat.api.dto;

/**
 * 上报已读位置，会话 ID 由请求路径指定。
 *
 * @param lastReadMessageId 该会话中用户实际看到的最后一条消息 ID
 */
public record MarkReadRequest(
        @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Long lastReadMessageId
) {}
