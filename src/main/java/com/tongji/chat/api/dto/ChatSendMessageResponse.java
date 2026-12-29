package com.tongji.chat.api.dto;

/**
 * 首次发送与幂等重试使用同一响应结构。
 *
 * @param message 本次新建或先前已保存的消息
 * @param duplicated 为 true 表示命中先前请求，未再次写入消息
 */
public record ChatSendMessageResponse(
        ChatMessageResponse message,
        boolean duplicated
) {}
