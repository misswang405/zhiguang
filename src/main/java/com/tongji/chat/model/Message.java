package com.tongji.chat.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** 持久化消息。主键用于定位，展示顺序和已读进度由会话内序号决定。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Message {
    public static final int STATUS_NORMAL = 1;

    private Long id;
    /** 所属会话 ID。 */
    private Long conversationId;
    /** 会话内从 1 开始递增的序号，用于排序、分页和已读计算。 */
    private long seq;
    /** 发送人 ID。 */
    private Long senderId;
    /** 接收人 ID。 */
    private Long receiverId;
    /** 客户端消息标识，同一条消息的上传、发送和重试必须一致。 */
    private String clientMsgId;
    /** 消息类型，text 为文本，image 为图片。 */
    private String msgType;
    /** 文本正文，图片消息留空。 */
    private String content;
    /** 上传接口返回的媒体 ID，文本消息留空。 */
    private Long mediaId;
    /** 图片元数据，包含媒体标识、尺寸、类型和字节数。 */
    private String payload;
    /** 消息状态，1 正常，2 撤回。 */
    private Integer status;
    private Instant createdAt;
}
