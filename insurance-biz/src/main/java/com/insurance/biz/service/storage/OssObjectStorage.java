package com.insurance.biz.service.storage;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.ObjectMetadata;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

/**
 * 阿里云 OSS 实现。
 * <p>
 * bucket 必须是私有的：这里不生成公开 URL，下载统一经过 Java 的鉴权接口。
 */
@Component
public class OssObjectStorage implements ObjectStorage {

    private final OSS client;
    private final String bucket;

    public OssObjectStorage(
            @Value("${storage.oss.endpoint}") String endpoint,
            @Value("${storage.oss.bucket}") String bucket,
            @Value("${storage.oss.access-key-id}") String accessKeyId,
            @Value("${storage.oss.access-key-secret}") String accessKeySecret) {
        if (isBlank(endpoint) || isBlank(bucket)
                || isBlank(accessKeyId) || isBlank(accessKeySecret)) {
            throw new IllegalStateException(
                    "OSS 配置缺失，请检查 .env 里的 OSS_ENDPOINT / OSS_BUCKET / "
                            + "OSS_ACCESS_KEY_ID / OSS_ACCESS_KEY_SECRET");
        }
        this.client = new OSSClientBuilder().build(endpoint, accessKeyId, accessKeySecret);
        this.bucket = bucket;
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentType(contentType);
        metadata.setContentLength(content.length);
        client.putObject(bucket, key, new ByteArrayInputStream(content), metadata);
    }

    @Override
    public InputStream get(String key) {
        return client.getObject(bucket, key).getObjectContent();
    }

    @Override
    public void delete(String key) {
        client.deleteObject(bucket, key);
    }

    @PreDestroy
    public void shutdown() {
        client.shutdown();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
