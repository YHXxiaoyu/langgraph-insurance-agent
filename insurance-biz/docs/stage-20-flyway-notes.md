# 阶段 20：Flyway 表结构版本化

> 之前所有改表都是手工连库跑 ALTER，靠记忆维护顺序。
> 这一轮把表结构纳入版本管理：脚本进 Git，启动时自动执行，执行记录可查。

---

## 一、解决什么问题

| 之前 | 问题 |
|---|---|
| `deploy/mysql/init/01-schema.sql` | 只在空卷执行一次，新环境拿不到后续改动 |
| 手工 ALTER | 哪台机器跑过、按什么顺序跑，全靠脑子记 |
| 多环境 | 本地、测试、生产的表结构可能悄悄不一致 |
| 常见问题 | "改表怎么上线？"只能答"手动跑 SQL" |

---

## 二、接入方式

### 1. 依赖

```xml
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-core</artifactId>
</dependency>
<dependency>
    <groupId>org.flywaydb</groupId>
    <artifactId>flyway-mysql</artifactId>
</dependency>
```

版本由 Spring Boot 3.5 的依赖管理决定。

### 2. 脚本目录

```
insurance-biz/src/main/resources/db/migration/
  V1__baseline.sql         当前完整结构（引入 Flyway 时的快照）
  V2__claim_list_index.sql  增量：理赔列表索引
```

命名规则：`V<版本号>__<描述>.sql`，两个下划线。

### 3. 配置

```yaml
spring:
  flyway:
    enabled: true
    locations: classpath:db/migration
    baseline-on-migrate: true
    baseline-version: 1
    validate-on-migrate: true
```

- **全新的空库**：Flyway 直接从 V1 开始执行，建出完整结构
- **已有数据的库**：没有 history 表时，把当前状态标记为 V1 基线，不重复建表
- **之后**：只执行版本号更大的脚本

### 4. 历史表

Flyway 自动建 `flyway_schema_history`：

| installed_rank | version | description | type | success |
|---|---|---|---|---|
| 1 | 1 | << Flyway Baseline >> | BASELINE | 1 |
| 2 | 2 | claim list index | SQL | 1 |

---

## 三、验证（2026-11-29）

| 步骤 | 结果 |
|---|---|
| 首次启动 | 已有库被标记为 V1 基线，未重复建表 |
| 新增 V2 | 启动时自动执行，`idx_claims_user_submitted` 创建成功 |
| 再次启动 | 校验通过，提示 "Current version: 2 / No migration necessary" |
| `mvn test` | 37 例通过（Flyway 在 Spring 上下文启动时执行） |
| 索引检查 | `(user_id, submitted_at DESC)` 存在 |

---

## 四、以后怎么改表

1. 在 `db/migration` 下新建 `V3__xxx.sql`
2. 写 `ALTER TABLE ...` 或 `CREATE TABLE ...`
3. 提交代码，启动/部署时自动执行

**已发布的脚本不能再改**：Flyway 会校验文件 checksum，改了会拒绝启动。
要修正，只能新增一个版本。

---

## 五、必须注意的三件事

### 1. baseline 只对"结构已经是 V1"的库安全

当前本地开发库已经是最新结构，所以 baseline 正确。

但**虚拟机上的库还是旧结构**（支付、通知、角色、被保人等表/列都没有）。
直接部署新版本时，Flyway 会把它也当成 V1 基线，然后跳过 V1——
结果就是缺表缺列，应用起不来。

部署到虚拟机前必须二选一：

- 跑一次"旧结构 → V1"的升级脚本（把之前手工执行的 ALTER/CREATE 补上）
- 或者重建演示库（测试数据可丢）

### 2. `01-schema.sql` 只保留为容器初始化兜底

MySQL 容器的 `docker-entrypoint-initdb.d` 在空卷时执行它。
它必须与 **V1** 保持一致，**不要把 V2 及以后的内容加进去**——
否则容器先建了索引，Flyway 再执行 V2 会因对象已存在而失败。

表结构的唯一事实来源是 `db/migration`。

### 3. 只向前，不自动回滚

Flyway 社区版不生成回滚脚本。改错了要么写一个新的修正版本，要么从备份恢复。
生产环境改表前要先备份。

---

## 六、边界

- 种子数据（产品、演示用户）不在 Flyway 里，仍由容器初始化脚本负责
- 没有接入 CI 自动执行，目前依赖应用启动
- 没有做"扩展 → 迁移 → 收缩"的零停机演练；当前加的都是可空列/新表，不影响老代码

---

## 七、设计小结

> "表结构变更我走 Flyway：DDL 写成版本化脚本跟代码一起提交，
> 应用启动时按顺序执行没跑过的脚本，记录在 `flyway_schema_history` 里。
> 已有库第一次接入用 baseline 标记当前版本，不重复建表。
> 已执行的脚本不可修改，只能新增版本；复杂变更按'先加可空列、回填、再加约束'分步上线。"
