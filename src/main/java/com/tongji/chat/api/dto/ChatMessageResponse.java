package com.tongji.chat.api.dto;

/**
 * 长整型标识与序号以字符串返回，避免浏览器整数精度损失。
 *
 * @param id 服务端消息 ID，用于去重和请求定位
 * @param conversationId 所属会话 ID
 * @param sequence 会话内从 1 开始递增的序号，用于排序、分页和已读计算
 * @param senderId 发送人 ID
 * @param receiverId 接收人 ID
 * @param clientMsgId 客户端消息标识，同一条消息的上传、发送和重试必须一致
 * @param type 消息类型，text 为文本，image 为图片
 * @param content 文本正文，图片消息留空
 * @param payload 图片元数据，包含媒体标识、尺寸、类型和字节数
 * @param status 消息展示状态，normal 表示正常，withdrawn 表示已撤回且正文和载荷均为空
 * @param createdAt 创建时间
 */
public record ChatMessageResponse(
        String id,
        String conversationId,
        String sequence,
        String senderId,
        String receiverId,
        String clientMsgId,
        String type,
        String content,
        java.util.Map<String, Object> payload,
        String status,
        java.time.Instant createdAt
) {}
