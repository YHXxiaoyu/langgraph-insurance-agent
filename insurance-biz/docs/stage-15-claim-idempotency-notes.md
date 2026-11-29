# 阶段 15：理赔提交幂等

> 订单早就有幂等键，理赔一直漏着 —— 用户连点两下「提交理赔申请」，
> 库里就是两条报案。这一轮补上。

---

## 一、为什么不能照抄订单的键

订单的幂等键是「用户 + 方案 + 明细 + 试算」算出来的，因为它有**天然唯一身份**：
同一个人、同一个方案、同一批明细、同一份报价，重复提交一定是同一笔订单。

理赔没有这个东西：

- 同一张保单，一年里真的可能报两次案（两次不同的住院）
- 同一个用户、同一张保单、同一种类型，内容完全可能相同

如果用「用户 + 保单 + 类型 + 金额 + 描述」做确定性键，第二次真实报案会被永久挡住。
所以这里必须换一种思路：**由客户端为"这一次提交"生成一个 `requestId`**。

| | 订单 | 理赔 |
|---|---|---|
| 唯一身份从哪来 | 业务事实（方案 + 明细） | 客户端生成（requestId） |
| 重复提交 | 键相同 → 返回旧单 | requestId 相同 → 返回旧理赔 |
| 新的意图 | 换方案 / 换明细 / 重新试算 | 换 requestId |
| 数据库约束 | `uk_orders_idempotency` | `uk_claims_idempotency` |

---

## 二、实现

### 2.1 入参

`CreateClaimDTO` 增加必填的 `requestId`（最长 64 位）。

前端在**一次提交**的生命周期里复用它：

```tsx
const [requestId, setRequestId] = useState(() => newRequestId());

// 提交成功后才换新的；失败重试继续用同一个
setRequestId(newRequestId());
```

- 网络超时、用户连点、前端重试 → 同一个 requestId → 后端返回同一条理赔
- 提交成功后再报一次案 → 新 requestId → 新理赔
- 改了金额或事故描述再提交 → 键里的内容变了 → 也会生成新理赔

### 2.2 键

```
MD5(用户 id | claim | requestId | 保单 id | 类型 | 金额 | 描述)
```

金额先 `stripTrailingZeros().toPlainString()`，描述先 `trim()`，
避免 `1000` 与 `1000.00`、`"住院"` 与 `" 住院 "` 被当成两次提交。

内容也进键，是为了防止客户端错误复用 requestId 却改了内容 ——
那种情况应该生成新理赔，而不是把旧记录返回给用户。

### 2.3 落库与并发

```java
String key = idempotencyKey(userId, dto);
Claim existing = lambdaQuery().eq(Claim::getIdempotencyKey, key).one();
if (existing != null) {
    return toVO(existing, policy);
}

claim.setIdempotencyKey(key);
try {
    save(claim);
} catch (DuplicateKeyException e) {
    return toVO(lambdaQuery().eq(Claim::getIdempotencyKey, key).one(), policy);
}
```

"先查再插"只是快路径，真正兜底的是 `uk_claims_idempotency` 唯一索引。

### 2.4 表结构

```sql
ALTER TABLE claims
  ADD COLUMN idempotency_key VARCHAR(64) NULL COMMENT '客户端提交幂等键' AFTER status,
  ADD UNIQUE KEY uk_claims_idempotency (idempotency_key);
```

`idempotency_key` 允许为 NULL：历史数据没有键，MySQL 唯一索引允许多个 NULL，
所以存量记录不会互相冲突。

`deploy/mysql/init/01-schema.sql` 已同步，**新环境建库会直接带上这一列**。

> ⚠️ 这次是第一次真正改线上表结构。项目的 init SQL 只在空卷执行一次，
> 所以已有的库必须手动执行上面的 ALTER。这也再次说明：
> 下一步应该引入 Flyway / Liquibase，把「建表」和「改表」统一成版本化脚本。

---

## 三、验证（2026-11-29）

### 单元测试

新增 `ClaimIdempotencyTest`（3 例）：

1. 同一份提交重复计算，键相同（金额 1000 / 1000.00、描述首尾空格都不影响）
2. requestId 不同就是两次报案，键不同
3. 复用 requestId 但金额 / 类型 / 保单变了，键不同

全量：**33 例通过**。

### 接口实测

临时用户 → 试算 → 直投 → 支付 → 报案：

| 操作 | 结果 |
|---|---|
| 同一 requestId 提交两次 | 返回同一条理赔，`claims_total = 2`（含第三次） |
| 换 requestId 提交一次 | 新理赔，单号不同 |
| 两次提交的理赔单号 | 互不相同 |

测试数据已清理。

---

## 四、这一段能讲什么

> "幂等键的本质是**同一个意图重试要同键，不同意图要不同键**。
> 订单的业务事实本身就能当意图，理赔不行 —— 同一张保单可以真的报两次案，
> 所以只能让客户端生成 requestId。键里再带上内容，是为了防止客户端复用 id
> 却改了内容，那种情况应该算一次新提交。"

---

## 五、下一步

**后台审核端最小集**（约 1.5 天）：

- `users.role`（customer / operator）+ JWT 带 role + `/api/v1/admin/**` 只允许 operator
- 理赔状态流转：`submitted → reviewing → approved / rejected → paid`，
  非法迁移 409，`UPDATE ... WHERE status = 原状态` 做乐观并发
- 前端 `/admin` 页面：按状态筛理赔、详情、两个按钮

做完这一步，`claims.status` 的四个"死状态"才真正活过来，
"谁把 submitted 改成 approved" 这个问题才有答案。
