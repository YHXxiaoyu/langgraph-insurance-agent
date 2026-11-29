package com.insurance.biz.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 理赔材料元数据。文件本体在 OSS，这里只存对象 key 和展示信息。
 */
@Data
@TableName("claim_materials")
public class ClaimMaterial {

    @TableId(type = IdType.INPUT)
    private String id;

    private String claimId;

    private Long userId;

    /** OSS 对象 key：claims/{claimId}/{uuid}，不使用用户原始文件名 */
    private String objectKey;

    /** 用户上传时的文件名，仅用于展示和下载时的文件名 */
    private String originalName;

    private String contentType;

    private long sizeBytes;

    private LocalDateTime createdAt;
}
