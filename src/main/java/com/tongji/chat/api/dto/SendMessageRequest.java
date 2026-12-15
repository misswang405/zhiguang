package com.tongji.chat.api.dto;

/**
 * 文本填写 content，图片填写 mediaId，两者互斥。
 *
 * @param conversationId 所属会话 ID
 * @param clientMsgId 客户端消息标识，同一条消息的上传、发送和重试必须一致
 * @param type 消息类型，text 为文本，image 为图片
 * @param content 非空白文本，最多 2000 个 Unicode 码点，图片消息留空
 * @param mediaId 上传接口返回的媒体 ID，文本消息留空
 */
public record SendMessageRequest(
        @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Positive Long conversationId,
        @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 64) String clientMsgId,
        @jakarta.validation.constraints.NotBlank String type,
        String content,
        @jakarta.validation.constraints.Positive Long mediaId
) {}
