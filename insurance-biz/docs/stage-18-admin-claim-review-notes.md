# 阶段 18：理赔审核端

> 之前 `claims.status` 定义了 5 个状态，代码只写入 `submitted`，
> 另外四个全是死状态。这一轮补上运营角色和状态机，让理赔真正能走到结案。

---

## 一、三个决定

| 决定 | 选择 | 理由 |
|---|---|---|
| 核定金额 | 单独一列 `claims.settled_amount` | 复用 `amount` 会覆盖"用户申请了多少" |
| 状态流水 | 新增 `claim_status_logs` | 谁改的、为什么改，必须可回溯 |
| 运营账号 | 新建 `operator` | 方便两个浏览器分别演用户和运营 |

数据库已执行：

```sql
ALTER TABLE users ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'customer';
ALTER TABLE users ADD CONSTRAINT chk_users_role CHECK (role IN ('customer', 'operator'));

ALTER TABLE claims ADD COLUMN settled_amount DECIMAL(14,2) NULL;

CREATE TABLE claim_status_logs (
    id CHAR(36) PRIMARY KEY,
    claim_id CHAR(36) NOT NULL,
    from_status VARCHAR(30) NOT NULL,   -- 初始提交记 none
    to_status VARCHAR(30) NOT NULL,
    operator_id BIGINT NOT NULL,
    note VARCHAR(500),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);
```

`created_at` 用毫秒精度：同一秒内连续操作时，秒级时间会导致流水顺序不确定。

---

## 二、权限模型

```
users.role = customer | operator      -- 一张表，两类账号
POST /api/v1/auth/login               -- 客户入口：拒绝 operator
POST /api/v1/admin/auth/login         -- 运营入口：只接受 operator
/api/v1/admin/**                      -- 只允许 ROLE_OPERATOR
POST /orders、/orders/direct、/claims、/payments  -- 只允许 ROLE_CUSTOMER
```

关键设计：**角色从数据库读，不从 JWT 读**。

`JwtAuthenticationFilter` 本来就每个请求回库查用户，
`LoginUser.getAuthorities()` 直接读 `user.getRole()`。于是：

- 运营被降级，旧 token 立刻失去审核权限
- JWT 只放 userId / username，不放角色
- 登录接口返回 role 只是给前端决定"用哪个入口"

**身份是分开的，不是"运营顺便也能当客户"**：

- 注册接口永远只产生 customer，运营账号只能由运维开通
- 客户登录拒绝运营账号，运营登录拒绝客户账号
- 运营不能下单、报案、发起支付；职责分离，避免运营以个人身份进入交易链路
- 前端运营走独立登录页 `/admin/login`，登录后直接落审核台；
  运营访问 `/` 也会被送回审核台，不再看到客户商城

这是 **B 方案**：同一个 `users` 表、按 `role` 分类型，但入口、权限、界面都分开。
更彻底的做法是独立的 `operators` 表和独立鉴权（状态流水还要区分
`actor_type + actor_id`），本项目暂时不需要，边界写在这里。

---

## 三、状态机

```
submitted ──→ reviewing ──→ approved ──→ paid
    │             │
    └─────────────┴──→ rejected（终态）
```

不在迁移表里的组合一律 **409**。

两条跨字段规则（注解表达不了，放在 service）：

| 目标状态 | 要求 |
|---|---|
| approved | `settledAmount > 0` |
| rejected | `note` 非空（拒赔理由） |

---

## 四、并发：状态条件更新（乐观锁）

```java
boolean updated = lambdaUpdate()
        .eq(Claim::getId, claimId)
        .eq(Claim::getStatus, from)          // 带上读到的原状态
        .set(Claim::getStatus, target)
        .set(target.equals("approved"), Claim::getSettledAmount, dto.settledAmount())
        .update();
if (!updated) {
    throw new ConflictException("理赔状态已被其他人修改，请刷新后重试");
}
```

- 不做 `SELECT ... FOR UPDATE`，不引入分布式锁
- 两个审核员同时点，只有一个 UPDATE 影响 1 行，另一个影响 0 行 → 409
- 和订单取消、支付回调是同一套 CAS 思路
- 理赔状态单向前进，不存在 ABA，所以状态当条件就够，不需要版本号

---

## 五、状态流水

每个变化写一条：

| 字段 | 含义 |
|---|---|
| from_status / to_status | 从哪到哪；用户提交记 `none → submitted` |
| operator_id | 操作人（用户提交时就是本人） |
| note | 理由；拒赔必填 |
| created_at | DATETIME(3) |

写流水和改状态在同一个事务里：状态变了流水一定在；
流水写失败，状态也会回滚。

---

## 六、接口

```
GET   /api/v1/admin/claims?status=&page=&pageSize=   理赔队列（可按状态筛）
GET   /api/v1/admin/claims/{id}                      详情 + 完整流水
PATCH /api/v1/admin/claims/{id}/status               状态流转
```

请求体：

```json
{ "status": "approved", "settledAmount": 800, "note": "材料齐全" }
```

返回 `AdminClaimVO`：比用户视角多了用户姓名、核定金额、状态流水。

---

## 七、前端

- 顶栏在运营登录后多一个「理赔审核」入口（普通用户看不到）
- `/admin` 页面：状态筛选 + 表格 + 分页
- 操作按钮随状态变化：
  - `submitted` → 开始审核 / 拒赔
  - `reviewing` → 通过（填核定金额）/ 拒赔（填理由）
  - `approved` → 确认赔付
- 详情抽屉：完整字段 + 状态流水时间线
- 用户端理赔卡在 `approved / paid` 后显示核定金额

---

## 八、验证（2026-11-29）

| 场景 | 结果 |
|---|---|
| 运营走客户登录 | 403「运营账号请使用运营登录入口」 |
| 运营走运营登录 | 200，`role=operator` |
| 客户走运营登录 | 403「该账号不是运营账号」 |
| 客户走客户登录 | 200，`role=customer` |
| 运营下单 | 403（Security 层拦截，不是业务层） |
| 客户下单（空 body） | 400（放行后由参数校验拒绝） |
| 客户访问审核接口 | 403 |
| 审核链路 | submitted → reviewing → approved(800) → paid |
| 用户视角 | 状态 `approved`，核定金额 `800` |
| 非法迁移 paid → reviewing | 409 |
| 拒赔不填理由 | 400「拒赔必须填写理由」 |
| 拒赔填理由 | 200，终态 rejected |
| 流水顺序 | none→submitted → submitted→reviewing → reviewing→approved → approved→paid |
| 单元测试 | 37 例通过 |

测试数据已清理，保留 `operator` 账号（密码 `123456`）。

---

## 九、边界

- **只有两个角色**，不做 RBAC、菜单权限、数据权限
- **单级审核**，没有复核/多级审批
- **没有通知**：状态变了用户只能自己刷新看（下一阶段可做站内信）
- **赔付只是标记状态**，没有真实打款

---

## 十、设计小结

> "理赔状态不是随便 UPDATE，而是有一张迁移表，非法迁移返回 409。
> 两个审核员同时操作时，用 `WHERE status = 原状态` 的条件更新做并发控制，
> 影响 0 行就说明别人先改了。
> 角色从数据库读而不是从 JWT 读，所以降级立刻生效；
> 每次状态变化写一条流水，谁改的、为什么改都能查回来。"
