# 阶段 13：直接投保 —— 把购买入口从 AI 方案里解耦

> 一句话：**原来只有 AI 生成方案才能下单，现在商城里点「立即投保」也能买。**
> 这一步改的不是功能多少，而是系统的定位——业务不再围着 AI 转。

---

## 一、改之前是什么样

下单接口的唯一入参是方案：

```java
public record CreateOrderDTO(
        @NotBlank String planId,
        @NotEmpty List<String> itemIds,
        String threadId,
        String quoteId
) {}
```

前端 `/apply` 页面也只有一处入口：`AdvisorPage` 方案产品卡上的「去投保」
（`App.tsx` 里 `applyPath` 的唯一调用方）。于是整条链路是：

```
AI 生成方案 → 方案明细 → 订单 → 保单
```

结论很直接：**没有 AI，用户连购物车都没有。** 试算、保单、理赔的接口虽然独立，
但「下单」这个动作绑死在方案项上。这也是「业务像 AI 的脚手架」这个判断最有依据的一点。

---

## 二、改成了什么样

两条下单入口，最终汇入同一张 `orders` 表和同一套支付逻辑：

```
方案入口（老）：顾问 → 确认方案 → /apply?plan_id&item_id → POST /orders
直投入口（新）：商城 → 立即投保 → /apply?product_id      → POST /orders/direct
```

### 2.1 新增接口

`POST /api/v1/orders/direct`

```json
{ "productId": 6, "quoteId": "7dd61c6e-...", "threadId": null }
```

`quoteId` 是**必填**的。理由：没有方案项兜底，价格只能来自试算；
不强制的话就只能拿 `products.min_premium` 或 0 猜一个，等于把定价权变成掷骰子。

### 2.2 订单项怎么存

`orders.items` 是 JSON 数组，直接投保时合成一条：

```json
[{
  "plan_id": null,
  "plan_item_id": null,
  "product_id": 6,
  "product_name": "……",
  "premium": 227.59,
  "priority": 0
}]
```

`pay()` 里靠 `plan_item_id == null` 区分两条路径：

```java
for (OrderItem item : order.getItems()) {
    if (item.getPlanItemId() == null) {
        policyService.issueForOrder(order.getUserId(), order.getId(), item.getProductId());
    } else {
        planService.markItemInsured(item.getPlanId(), item.getPlanItemId());
    }
}
```

这样支付、取消、列表、详情、越权校验**全部复用**，只多了两处分支。

### 2.3 幂等键

| 入口 | 公式 | 说明 |
|---|---|---|
| 方案 | `MD5(userId \| planId \| 排序后的 itemIds \| quoteId)` | 不变 |
| 直投 | `MD5(userId \| direct \| productId \| quoteId)` | 新增 |

直投的键单独一个方法、加 `direct` 段，两种来源永远不会撞，线上排查也能一眼看出入口。

取消时依旧把 `idempotency_key` 置 NULL —— MySQL 唯一索引允许多个 NULL，
用户取消后可以用**同一份报价**重新下单，这一点实测通过。

### 2.4 保单主键

| 来源 | sourceKey | 最终主键 |
|---|---|---|
| 方案项 | `itemId`（裸 id，**不能加前缀**） | `nameUUID("policy:" + itemId)` |
| 直投 | `order:{orderId}:{productId}` | `nameUUID("policy:order:{orderId}:{productId}")` |

方案路径的主键算法一个字没改，历史保单 ID 保持稳定；
直投按「订单 + 产品」派生，同一订单重复支付、并发支付都只会得到同一张保单。

公共逻辑抽成私有 `issue(userId, productId, sourceKey)`，两个公开方法各三行。

---

## 三、为什么不需要 DDL

| 担心的点 | 实际情况 |
|---|---|
| 订单要有 plan_id 列 | 没有这一列，方案信息一直在 `items` JSON 和 `recommendation_snapshot` 里 |
| 方案快照非空 | `recommendation_snapshot` 本身可空；直投写 `{"source":"direct",...}`，便于区分来源 |
| items 非空约束 | 合成了一条 `OrderItem`，满足 `items JSON NOT NULL` |
| 保单要关联订单 | `policies` 表没有 plan/item 列，主键派生就够了 |

所以本轮**零迁移脚本**。这也是当初把订单项存 JSON、把保单主键做成派生值换来的好处。

---

## 四、前端改动

| 文件 | 改动 |
|---|---|
| `HomePage.tsx` | 产品详情弹窗 footer：关闭 / 咨询顾问 / **立即投保**（主按钮换成投保） |
| `App.tsx` | `onApplyProduct(productId) → /apply?product_id=`；投保页多一个 `onBackHome` |
| `ApplicationPage.tsx` | 按 URL 参数分三种模式：`plan`（有 plan_id + item_id）/ `direct`（只有 product_id）/ `invalid`；支付按模式走两个接口；返回按钮文案随模式变 |
| `api.ts` | 新增 `createDirectOrder` |
| `types.ts` | 不用改，`OrderItem` 的 `plan_id` 本来就可空 |

`tsc --noEmit` 通过。

---

## 五、测试与验收（2026-11-29）

### 单元测试

- `OrderIdempotencyTest` 从 4 例扩到 7 例：直投同参数同键、换试算/产品/用户键不同、两种来源不互撞
- 新增 `PolicyKeyTest` 2 例：同一来源主键稳定、不同订单/产品不撞、两种来源不撞
- 全量：**Tests run: 30, Failures: 0**

### 接口实测（本地后端 + 远端 MySQL）

| 场景 | 结果 |
|---|---|
| 试算 300 万保额 30 岁男性 | 227.59 元，24 小时有效 |
| 直投下单 | `OD202611291037204CA158`，待支付 |
| 支付 | `paid`，保单 `AH20261129CA3E0C7D13`，2026-11-29 → 2027-11-29 |
| 同一报价重复下单 | 返回同一张订单 |
| 重复支付 | 返回同一张保单，保单数仍为 1 |
| 产品与报价不匹配 | 400「试算报价与所选产品不一致」 |
| 缺 quoteId | 400「quoteId 不能为空，直接投保必须基于试算报价」 |
| 不存在的报价 | 404「试算记录不存在」 |
| 未登录调用 | 401 |
| 取消后用同一报价重新下单 | 生成新订单，旧单支付返回 400「不能支付」 |
| **方案老路径回归** | 方案项 `insured`、方案 `insured`、保单正常发出 |

测试数据已清理：临时用户及其订单、保单、试算、方案全部删除，库内恢复到 2 个用户。

---

## 六、这一步改变了什么

| | 改之前 | 改之后 |
|---|---|---|
| 购买入口 | 只有 AI 方案卡 | 商城 + AI 方案两条 |
| 方案的角色 | 购物车（唯一） | 一种购买方式 |
| 删掉 AI 后 | 下不了单 | 投保链路完整可用 |
| 定位 | 业务是 AI 的底座 | 业务系统 + 一个可选 Agent 模块 |

**仍然没做的**（主动交代，别等被问）：

1. 没有后台审核端 —— 理赔状态仍然只到 `submitted`，「谁改状态」答不出来
2. 没有材料上传 —— MinIO 仍零代码
3. 商品没有运营入口 —— 上下架只能改库
4. 支付仍是假的 —— 点支付直接把订单标成已支付

下一步优先级：**理赔幂等键（2 小时）→ 后台审核端最小集（1.5 天）**。

---

## 七、面试讲法（30 秒）

> “最初下单接口强依赖 AI 生成的方案，用户不咨询顾问就买不了。我把购买入口从方案里解耦出来：
> 新增一条「产品 + 试算」的直投链路，订单项合成一条、用 `plan_item_id` 是否为空分流支付逻辑；
> 幂等键和保单主键各自扩了一种来源，方案路径的旧主键一个没变。
> 这件事让我意识到，模块化的判据不是目录结构，是**能不能被摘除**。”
