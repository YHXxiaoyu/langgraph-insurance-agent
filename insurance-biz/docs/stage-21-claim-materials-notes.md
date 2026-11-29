# 阶段 21：理赔材料上传（阿里云 OSS）

> 之前理赔只有一份"按条款生成的材料清单"，用户没有地方真正上传病历和发票。
> 审核端上线后，审核员看不到材料就只能在页面上点按钮 —— 这一轮把材料补上。

---

## 一、为什么现在做

- 理赔业务的核心输入就是材料：病历、发票、诊断证明
- 审核员需要看材料才能判断通过还是拒赔
- MinIO 虽然在 compose 里，但一直是零代码；现在改用阿里云 OSS，不再维护本地对象存储

---

## 二、存储选型

| | MinIO（虚拟机内网） | 阿里云 OSS |
|---|---|---|
| 外网访问 | 只有局域网能连 | 任何环境都能访问 |
| 运维 | 自己维护容器和磁盘 | 云服务负责 |
| 演示 | 换环境就断 | 打开就能用 |
| 成本 | 免费但占 VM 资源 | 演示量几乎可忽略 |

结论：用 OSS。代码里保留 `ObjectStorage` 接口，以后换 MinIO / S3 只加一个实现。

---

## 三、安全约束

1. **Bucket 私有**，不生成公开 URL
2. **RAM 子账号**，只授予该 bucket 的 `PutObject / GetObject / DeleteObject`
3. **密钥只进 `.env`**（已 gitignore），不进仓库、不进 compose 默认值
4. **对象 key 不用原文件名**：`claims/{claimId}/{uuid}`，避免路径穿越、重名覆盖和信息泄露
5. **下载必须经过 Java 鉴权接口**，浏览器不直接访问 OSS

---

## 四、数据模型

Flyway `V3__claim_materials.sql`：

```sql
CREATE TABLE claim_materials (
    id            CHAR(36)     NOT NULL,
    claim_id      CHAR(36)     NOT NULL,
    user_id       BIGINT       NOT NULL,
    object_key    VARCHAR(255) NOT NULL,
    original_name VARCHAR(255) NOT NULL,
    content_type  VARCHAR(100) NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_claim_materials_key (object_key),
    KEY idx_claim_materials_claim (claim_id, created_at)
);
```

数据库只存元数据，文件本体在 OSS。

---

## 五、接口

```
POST   /api/v1/claims/{id}/materials                 上传（multipart，字段名 file）
GET    /api/v1/claims/{id}/materials                 列表
GET    /api/v1/claims/{id}/materials/{mid}/download  下载
DELETE /api/v1/claims/{id}/materials/{mid}           删除

GET    /api/v1/admin/claims/{id}/materials                 审核端列表
GET    /api/v1/admin/claims/{id}/materials/{mid}/download  审核端下载
```

### 限制

| 项 | 值 |
|---|---|
| 单文件 | ≤ 10MB（Spring multipart + Java 双重校验） |
| 单次理赔 | ≤ 10 个 |
| 类型 | PDF / JPG / PNG |
| 可修改阶段 | `submitted`、`reviewing`；结案后锁定 |

### 归属与状态

- 用户上传/查看/下载/删除都要求理赔属于本人，别人的理赔返回 404
- 审核端不按用户过滤，但路径在 `/api/v1/admin/**` 下，只允许 operator
- 删除：先删数据库记录，再删 OSS 对象；对象删除失败只留下孤儿文件，记日志

---

## 六、前端

- 理赔卡片增加「材料」按钮 → 右侧抽屉
- 抽屉内：上传按钮、文件列表（名称/大小/时间）、下载、删除
- 结案后上传和删除按钮禁用，文案提示"材料不能再修改"
- 审核台详情抽屉新增「理赔材料」区块，运营可下载
- 下载用带 JWT 的 fetch 拿 blob，不暴露 OSS 地址

---

## 七、验证（2026-11-29）

真实 OSS 链路：

| 场景 | 结果 |
|---|---|
| 上传 PDF | 201，文件名/大小正确 |
| 用户列表 | 1 条 |
| 用户下载 | 200，字节与上传一致 |
| 审核端列表 / 下载 | 1 条 / 200，字节一致 |
| 上传 .exe（octet-stream） | 400「只支持 PDF、JPG、PNG 格式」 |
| 删除 | 列表变 0，OSS 对象同步删除 |
| 审核通过后再上传 | 400「理赔当前状态为 approved，不能再修改材料」 |
| Flyway | V3 已执行，`claim_materials` 表存在 |
| 单元测试 | 37 例通过 |

---

## 八、踩过的坑

第一次上传报：

```
The bucket you are attempting to access must be addressed using the specified endpoint.
[Endpoint]: oss-cn-beijing.aliyuncs.com
```

`.env` 里写的是杭州 endpoint，但 bucket 在北京。把 `OSS_ENDPOINT` 改成
`oss-cn-beijing.aliyuncs.com` 后正常。

**规则：endpoint 的 region 必须和 bucket 所在地域一致**，否则 OSS 会拒绝访问。

---

## 九、边界

- 只按 MIME 判断类型，没有校验文件头；真实系统还要做病毒扫描
- 没有 OCR / 发票识别
- 没有分片上传、断点续传、文件版本
- 没有图片缩略图
- 没有给 OSS 配置生命周期规则（过期清理）

---

## 十、面试讲法

> "理赔材料我放在阿里云 OSS，bucket 私有，对象 key 用 UUID 而不是原文件名；
> 上传走 Java 中转，下载也必须经过鉴权接口，浏览器拿不到长期可用的 OSS 地址。
> 数据库只存元数据，文件和记录分开管理；
> 删除先删记录再删对象，对象删失败只留下孤儿文件，不影响业务。"
