package com.tongji.storage;

import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.PutObjectRequest;
import com.aliyun.oss.HttpMethod;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import com.tongji.storage.config.OssProperties;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.net.URL;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class OssStorageService {

    private final OssProperties props;

    public String uploadAvatar(long userId, MultipartFile file) {
       ensureConfigured();
       //获取原始文件名
        String filename = file.getOriginalFilename();
        String ext = "";
        //获取文件后缀名
        if(filename != null && filename.contains(".")){
            ext = filename.substring(filename.lastIndexOf("."));
        }
        //生成OSS存储路径 , objectKey 配置的文件夹前缀 / 用户ID - 毫秒级时间戳 . 文件后缀, avatar/1001-1718960000000.png
        String objectKey = props.getFolder() + "/" +userId + "-" + System.currentTimeMillis() + ext;
        //构建 OSS 客户端
        OSS client = new OSSClientBuilder().build(props.getEndpoint(), props.getAccessKeyId(), props.getAccessKeySecret());
        //执行文件上传
        try {
            PutObjectRequest request = new PutObjectRequest(props.getBucket(), objectKey, file.getInputStream());
            client.putObject(request);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "头像文件读取失败");
        } finally {
            client.shutdown();
        }

        return publicUrl(objectKey);


    }

    private String publicUrl(String objectKey) {
        if (props.getPublicDomain() != null && !props.getPublicDomain().isBlank()) {
            return props.getPublicDomain().replaceAll("/$", "") + "/" + objectKey;
        }
        return "https://" + props.getBucket() + "." + props.getEndpoint() + "/" + objectKey;
    }

    /**
     * 生成用于直传的 PUT 预签名 URL。
     * 客户端必须在上传时设置与签名一致的 Content-Type。
     *
     * @param objectKey 目标对象键
     * @param contentType 上传内容类型（如 text/markdown, image/png）
     * @param expiresInSeconds 有效期秒数（建议 300-900）
     * @return 可直接用于 PUT 上传的预签名 URL
     */
    public String generatePresignedPutUrl(String objectKey, String contentType, int expiresInSeconds) {
        //校验对象存储参数
        ensureConfigured();
        //创建OSS客户端实例
        OSS client = new OSSClientBuilder().build(props.getEndpoint(), props.getAccessKeyId(), props.getAccessKeySecret());
        //计算url过期时间
        try {
            Date exp = new Date(System.currentTimeMillis() + expiresInSeconds * 1000L);
            //构建预签名请求对象
            GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(props.getBucket(), objectKey, HttpMethod.PUT);
            request.setExpiration(exp);
            //可选设置 Content-Type 约束 一旦设置了 Content-Type，它就会被纳入签名计算。后续前端上传时，请求头里的 Content-Type 必须和这里完全一致，否则 OSS 会校验签名失败，返回 403 错误
            if(contentType != null && !contentType.isBlank()){
                request.setContentType(contentType);
            }
            //生成并返回预签名 URL
            URL url = client.generatePresignedUrl(request);
            return url.toString();
        } finally{
            client.shutdown();
        }
    }

    private void ensureConfigured() {
        if (props.getEndpoint() == null || props.getAccessKeyId() == null || props.getAccessKeySecret() == null || props.getBucket() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "对象存储未配置");
        }
    }
}
