package com.insurance.biz.service.storage;

import java.io.InputStream;

/**
 * 对象存储抽象。
 * <p>
 * 业务只依赖这三个动作；现在实现是阿里云 OSS，
 * 将来换 MinIO / S3 / 本地磁盘，只需要再加一个实现类。
 */
public interface ObjectStorage {

    /** 上传；key 由调用方生成，不使用用户原始文件名 */
    void put(String key, byte[] content, String contentType);

    /** 读取，返回的流由调用方负责关闭 */
    InputStream get(String key);

    /** 删除；对象不存在时静默成功 */
    void delete(String key);
}
