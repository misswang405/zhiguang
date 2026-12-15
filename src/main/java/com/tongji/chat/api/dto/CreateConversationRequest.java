package com.tongji.chat.api.dto;

/**
 * 发起单聊，当前用户由登录凭证确定。
 *
 * @param peerUserId 目标用户的正整数 ID，不能是当前用户本人
 */
public record CreateConversationRequest(
        @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Long peerUserId
) {}
