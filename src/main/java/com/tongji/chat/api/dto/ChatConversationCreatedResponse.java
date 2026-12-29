package com.tongji.chat.api.dto;

/**
 * 发起单聊的结果。
 *
 * @param conversation 当前用户视角的会话详情
 * @param created 本次请求新建会话时为 true
 */
public record ChatConversationCreatedResponse(
        ChatConversationResponse conversation,
        boolean created
) {}
