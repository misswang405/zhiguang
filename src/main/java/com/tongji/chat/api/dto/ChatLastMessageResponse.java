package com.tongji.chat.api.dto;

import java.time.Instant;

/**
 * 列表查询关联最后一条消息生成摘要，仅展示文本片段或图片占位文字。
 *
 * @param id 消息 ID
 * @param senderId 发送人 ID
 * @param type 消息类型，text 为文本，image 为图片
 * @param preview 会话列表摘要，图片使用占位文字
 * @param createdAt 创建时间
 */
public record ChatLastMessageResponse(
        String id,
        String senderId,
        String type,
        String preview,
        Instant createdAt
) {}
