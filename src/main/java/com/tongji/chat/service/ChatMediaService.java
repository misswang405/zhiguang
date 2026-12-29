package com.tongji.chat.service;

import com.tongji.chat.api.dto.ChatMediaResponse;
import com.tongji.chat.model.ChatImageContent;

import java.io.InputStream;
import java.util.Map;

/** 私信图片的临时上传、消息绑定、授权读取和存量迁移。 */
public interface ChatMediaService {
    /**
     * 上传并生成缩略图。成功上传后还需发送图片消息，才能完成绑定。
     *
     * @param conversation 目标会话 ID
     * @param user 当前上传人 ID
     * @param clientId 本次消息的幂等标识，同一标识不能替换文件
     * @param size 请求声明的文件字节数
     * @param file 由调用方关闭的图片流
     * @return 媒体信息及本次是否新建
     * @throws com.tongji.common.exception.BusinessException 无权上传、文件无效、超额或存储操作失败
     */
    Upload upload(long conversation, long user, String clientId, long size, InputStream file);
    /**
     * 在发送事务内按会话、上传人、客户端标识和媒体 ID 绑定临时图片。
     *
     * @return 可写入消息载荷的图片元数据，不含存储地址
     */
    Map<String, Object> bind(long conversation, long user, String clientId, long mediaId);
    /** 验证成员身份及图片归属。variant 可取 thumbnail 或 original，返回内容类型和流式写入回调。 */
    Download read(long conversation, long messageId, long user, String variant);
    /** 回收过期且未绑定的临时图片，删除失败时保留记录供后续重试。 */
    void cleanup();
    /** 从受信任的本地目录读取按消息 ID 命名的原图和摘要，逐条迁移并检查绑定关系。 */
    void migrateLegacyImages(java.nio.file.Path directory);

    record Upload(ChatMediaResponse image, boolean created) {}
    record Download(String contentType, ChatImageContent content) {}
}
