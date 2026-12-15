package com.tongji.chat.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** 私信图片及其存储状态。上传完成后暂存，消息发送成功时绑定。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMedia {
    private Long id;
    /** 所属会话 ID。 */
    private Long conversationId;
    /** 上传人 ID，绑定时必须与发送人一致。 */
    private Long uploaderId;
    /** 客户端消息标识，同一条消息的上传、发送和重试必须一致。 */
    private String clientMsgId;
    /** 原始文件的 SHA-256 摘要，用于识别重试时的内容冲突。 */
    private String fingerprint;
    /** 私有桶中的原图对象键。 */
    private String objectKey;
    /** 私有桶中的 PNG 缩略图对象键。 */
    private String thumbnailKey;
    /** 服务端识别的原图 MIME 类型。 */
    private String contentType;
    /** 原图字节数。 */
    private long sizeBytes;
    /** 原图宽度，单位为像素。 */
    private int width;
    /** 原图高度，单位为像素。 */
    private int height;
    /** uploading 写入中，ready 待绑定，bound 已绑定，deleting 待清理。 */
    private String state;
    /** 临时图片过期时间，绑定后为空。 */
    private Instant expiresAt;
}
