package com.tongji.chat.storage;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.ObjectMetadata;
import com.tongji.chat.config.ChatProperties;
import com.tongji.chat.model.ChatImageContent;
import com.tongji.chat.model.ChatMedia;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import com.tongji.storage.config.OssProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.util.Objects;

/** 封装私信专用 OSS 桶。对象键只在服务端使用，客户端通过授权后的消息图片接口读取。 */
@Component
@RequiredArgsConstructor
public class ChatImageStorage {
    private final OssProperties oss;
    private final ChatProperties properties;

    public boolean configured() {
        String name = properties.getMedia().getPrivateBucket();
        return name != null && !name.isBlank() && !Objects.equals(name.trim(), oss.getBucket());
    }

    public ChatImageContent read(String key) {
        String bucket = bucket();
        // Check availability before committing the HTTP response, then stream the private object.
        OSS client = storage();
        try {
            if (!client.doesObjectExist(bucket, key)) {
                throw new BusinessException(ErrorCode.DM_MEDIA_NOT_FOUND);
            }
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
        } finally {
            client.shutdown();
        }
        // 实际传输在响应回调中执行，预检查使用的客户端此时已关闭，需要重新打开对象流。
        return output -> {
            OSS source = storage();
            try (var object = source.getObject(bucket, key); var input = object.getObjectContent()) {
                input.transferTo(output);
            } finally {
                source.shutdown();
            }
        };
    }

    public void write(ChatMedia row, byte[] original, byte[] thumbnail) {
        String bucket = bucket();
        OSS client = storage();
        try {
            put(client, bucket, row.getObjectKey(), row.getContentType(), original);
            put(client, bucket, row.getThumbnailKey(), "image/png", thumbnail);
        } catch (RuntimeException failure) {
            throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
        } finally {
            client.shutdown();
        }
    }

    public void delete(ChatMedia row) {
        String bucket = bucket();
        OSS client = storage();
        try {
            client.deleteObject(bucket, row.getObjectKey());
            client.deleteObject(bucket, row.getThumbnailKey());
        } finally {
            client.shutdown();
        }
    }

    private void put(OSS client, String bucket, String key, String type, byte[] bytes) {
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentType(type);
        metadata.setContentLength(bytes.length);
        metadata.setHeader("x-oss-object-acl", "private");
        client.putObject(bucket, key, new ByteArrayInputStream(bytes), metadata);
    }

    private OSS storage() {
        if (oss.getEndpoint() == null || oss.getAccessKeyId() == null || oss.getAccessKeySecret() == null) {
            throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
        }
        return new OSSClientBuilder().build(oss.getEndpoint(), oss.getAccessKeyId(), oss.getAccessKeySecret());
    }

    /** 私信桶须单独配置，禁止回退到普通内容使用的公共桶。 */
    private String bucket() {
        if (!configured()) {
            throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
        }
        return properties.getMedia().getPrivateBucket().trim();
    }

}
