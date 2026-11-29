-- 理赔材料：用户上传的病历、发票、诊断证明等。
-- 文件本体存在阿里云 OSS，这里只存元数据和对象 key。
CREATE TABLE claim_materials (
    id            CHAR(36)     NOT NULL,
    claim_id      CHAR(36)     NOT NULL,
    user_id       BIGINT       NOT NULL,
    object_key    VARCHAR(255) NOT NULL COMMENT 'OSS 对象 key，不用原文件名',
    original_name VARCHAR(255) NOT NULL COMMENT '用户上传时的文件名，仅用于展示和下载',
    content_type  VARCHAR(100) NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_claim_materials_key (object_key),
    KEY idx_claim_materials_claim (claim_id, created_at),
    CONSTRAINT fk_claim_materials_claim FOREIGN KEY (claim_id) REFERENCES claims (id),
    CONSTRAINT fk_claim_materials_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '理赔材料';
