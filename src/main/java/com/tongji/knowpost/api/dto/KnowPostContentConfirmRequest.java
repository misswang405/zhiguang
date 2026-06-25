package com.tongji.knowpost.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 内容上传确认请求。
 */
public record KnowPostContentConfirmRequest(
        @NotBlank String objectKey,//OSS 对象存储中的唯一全局标识符
        @NotBlank String etag,//OSS 服务端自动生成的文件唯一标识（Entity Tag），本质是服务端根据已接收完整文件算出的 MD5 哈希串。
        @NotNull Long size,//文件实际字节大小。
        @NotBlank String sha256//前端在浏览器本地完整读取原始文件，预先计算出的 SHA256 哈希摘要。
) {}