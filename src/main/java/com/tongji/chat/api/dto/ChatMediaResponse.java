package com.tongji.chat.api.dto;

/**
 * 上传成功后用于发送图片消息的媒体信息。
 *
 * @param mediaId 发送时与原 clientMsgId 一起提交的媒体 ID
 * @param contentType 服务端识别的原图 MIME 类型
 * @param sizeBytes 原图字节数
 * @param width 原图宽度，单位为像素
 * @param height 原图高度，单位为像素
 * @param expiresAt 临时图片过期时间，绑定后为空
 */
public record ChatMediaResponse(
        String mediaId,
        String contentType,
        long sizeBytes,
        int width,
        int height,
        java.time.Instant expiresAt
) {}
