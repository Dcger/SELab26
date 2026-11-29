# M2 存储与网关模块审计报告（第 2/2 轮 · 只读复审）

## 一、提交基线、变更范围与门禁实测

- **基线提交 SHA**：`812abc63de2f90aa987b50725e42058883a0ff9b`（当前只读快照目录 `/tmp/ticket-review-ld6moy7b` 不含 `.git`，依据 [changes.patch](file:///tmp/ticket-review-ld6moy7b/evidence/changes.patch) 核对，本轮相对第 1 轮共变更 **13 个文件**、1,756 行补丁，其中新增 [PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java) 与 [RepositoryRoundOneAuditRegressionTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryRoundOneAuditRegressionTest.java)）。
- **变更文件清单**：
  - 模拟外部网关：[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java)、[MockThirdPartyAuthGateway.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/gateway/MockThirdPartyAuthGateway.java)。
  - 持久化核心与守卫：[DaoCoreRepositories.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/DaoCoreRepositories.java)、[EntityMappers.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java)、[InMemoryTicketDatabase.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java)、[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java)、[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java)。
  - Room Entity / DAO：[EventDao.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/dao/EventDao.java)、[OrderDao.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/dao/OrderDao.java)、[OrderEntity.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/entity/OrderEntity.java)。
  - M2 单测：[EntityMapperAndIntegrityTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java)、[RepositoryAndGatewayTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java)、[RepositoryRoundOneAuditRegressionTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryRoundOneAuditRegressionTest.java)。
- **分层纯度与全量门禁实测（`已复现`）**：
  - 纯 Java 层（`model/`、`dto/`、`exception/`、`repository/`、`gateway/`、`service/`）检查 `import android.*` 与 `import androidx.*` 均为 **0 处**；无跨层逆向依赖。
  - 执行 `./gradlew checkstyle testDebugUnitTest lintDebug --rerun-tasks`：**BUILD SUCCESSFUL**（32 actionable tasks 全部执行）。
    - **Checkstyle**：0 错误 0 警告。
    - **JUnit 单元测试**：**34/34 全部通过**（`EntityMapperAndIntegrityTest` 3 例、`RepositoryAndGatewayTest` 6 例、`RepositoryRoundOneAuditRegressionTest` 4 例、M1 三个测试类 20 例、`SmokeTest` 1 例）。
    - **Android Lint**：**0 errors，2 warnings**（仅既有 `AndroidManifest.xml` 的 `DataExtractionRules` 与 `MissingApplicationIcon`）。
  - 核对 Room 编译产物 [TicketingRoomDatabase_Impl.java](file:///tmp/ticket-review-ld6moy7b/app/build/generated/ap_generated_sources/debug/out/com/courseproj/ticketing/infra/db/TicketingRoomDatabase_Impl.java#L68-L98)：`orders` 表已生成 `CREATE UNIQUE INDEX IF NOT EXISTS index_orders_transaction_id ON orders (transaction_id)`，9 张表外键 `ON DELETE RESTRICT` 与零真实姓名/身份证号字段约束完好。

---

## 二、逐条复核上一轮报告、自审报告、处置与门禁结果

已逐份核对 [previous-agy.md](file:///tmp/ticket-review-ld6moy7b/evidence/previous-agy.md)、[previous-astra.md](file:///tmp/ticket-review-ld6moy7b/evidence/previous-astra.md)（上轮因配额上限跳过）、[previous-self-review.md](file:///tmp/ticket-review-ld6moy7b/evidence/previous-self-review.md)、[previous-fixes.md](file:///tmp/ticket-review-ld6moy7b/evidence/previous-fixes.md)、[previous-gate.log](file:///tmp/ticket-review-ld6moy7b/evidence/previous-gate.log) 及 [M1.md](file:///tmp/ticket-review-ld6moy7b/docs/audits/M1.md)：

| 来源与编号 | 上轮问题摘要 | 第 2 轮源码与测试复核结论 |
| :--- | :--- | :--- |
| `agy #1`（高） | `MockEscrowPaymentGateway.refund` 在 `CLOSED`/`CREATED` 凭空虚增余额与 `0.00` 锁死 | **彻底修复**（[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L270-L290)）：`CLOSED` 仅允 100% 延迟回调全退（托管余额净增 `0.00`）；`CREATED` 禁止 `0.00` 退款；`PAID` 保留 `0.00 <= refund <= orderAmount` 以兼容 `PlatformRule` `1.00` 退票费率；均已补单因子回归测试与状态保持断言。 |
| `agy #2`（高） | `Ticket` / `WaitlistEntry` 允许关联未付款或模式不匹配订单 | **彻底修复**（[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L142-L163)、[L195-L207](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L195-L207)）：未付款订单被拦截，`BUY` 订单禁绑 `WAITLISTING`/`WAITLIST_REFUNDED` 票，退票态兼容 `PAID`/`REFUNDED` 两种事务内更新顺序。 |
| `agy #3`（高） | 持久化更新缺少状态机单调性与不可变凭证/已发布核心守卫 | **部分修复（存在残余高危旁路）**：`Order` 与 `WaitlistEntry` 更新守卫闭环完整；但 **`Event` 在 `PENDING_REVIEW` 同态更新存在两步法篡改锁定价/容量/费率旁路、`PUBLISHED -> CANCELED` 可伪造 `canceledFromPublished=false` 逃避取消违约金、`PUBLISHED`/`FINISHED`/`CANCELED` 缺失多字段锁定守卫**（见下文发现 #1、#2、#3），且 `Ticket` 允许 `WAITLISTING -> REFUNDED` 凭空注入座位与二维码（见下文发现 #5）。 |
| `agy #4`（中） | `createEscrowPayment` 放行非 `CREATED` 会话 & 跨单重放 `transactionId` | **部分修复（留有合成交易号冲突漏洞）**：`createEscrowPayment` 已限制仅 `CREATED` 同参幂等，`captureEscrowPayment` 已校验跨单 `transactionId`；但 `refund` 自动合成 `"SETTLED-" + cleanOrderId` 时使用 `putIfAbsent` 且未调用 `assertTransactionIdUnusedByOtherOrder`，可与既有订单共享同一 `transactionId`（见下文发现 #4）。 |
| `agy #5`（中） | `validateCommentInsert` 未校验作者必须为 `PARTICIPANT` | **彻底修复**（[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L228-L232)）并已补单因子回归测试。 |
| `agy #6`（中） | `InMemoryTicketDatabase` 嵌套事务吞异常与 Room 语义不一致及 $O(N^2)$ 快照复制 | **彻底修复**（[InMemoryTicketDatabase.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java#L97-L136)）：通过 `RoomTicketDatabase` 公平 `ReentrantLock` 串行化 + `txDepth`/`txRollbackOnly` 顶层单次快照，内层失败即使被外层吞掉亦强制整笔回滚（含 `activeRuleRow`）并抛 `RuleViolationException`。 |
| `agy #7`（中） | `EntityMappers.toDomain(UserEntity)` 未拒绝跨角色污染列 | **彻底修复**（[EntityMappers.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java#L223-L246)）：四类角色均逐一检验非本角色专属列为 `null`/`0`，并已补 4 组单因子反例测试。 |
| `agy #8`（低） | `EventDao.findByStatus` 与内存版 `event_time IS NULL` 排序方向相反 | **彻底修复**（[EventDao.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/dao/EventDao.java#L28-L32)）：SQL 与内存均采用 `NULL` 排后 + `event_time ASC, event_id ASC` 并已补测试。 |
| `agy #9`（低） | `validateUserUpsert` 未保护 `delayCount`、`registeredAt`、`realNameVerified` | **彻底修复**（[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L29-L52)）。 |
| `agy #10`（低） | `MockThirdPartyAuthGateway` 域名大小写断联 & `orders.transaction_id` 跨单唯一 | **彻底修复**（[MockThirdPartyAuthGateway.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/gateway/MockThirdPartyAuthGateway.java#L70-L86)、[OrderEntity.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/entity/OrderEntity.java#L33)、[OrderDao.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/dao/OrderDao.java#L25-L26)）。 |
| `self-review S-1`（中） | 变长 ISO-8601 时间戳影响 SQLite 字典序 | **彻底修复**（[EntityMappers.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java#L53-L54)、[L522-L544](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java#L522-L544)）：输出 29 位定长纳秒时间戳 `uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS`，解析兼容定长与标准 ISO-8601。 |
| `self-review S-2`（中） | `Comment` / `EventSettlement` 缺少关联活动终态前置校验 | **彻底修复**（[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L237-L241)、[L261-L266](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L261-L266)）：评论强制 `FINISHED`，结算强制 `FINISHED`/`CANCELED`，上轮待确认项 #2 已消解。 |
| `self-review S-3`（低） | `RoomTicketDatabase.from(null)` 与 `TransactionManager` 空入参单测覆盖 | **彻底修复**（[RepositoryRoundOneAuditRegressionTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryRoundOneAuditRegressionTest.java#L326-L329)）。 |
| `agy 第 5 节` | 主键级 `equals`、复杂态往返与失败后状态断言补强 | **部分修复（引入 2 处局部断言退化）**：逐字段断言与边界态往返已大幅补强，但修改 `EntityMapperAndIntegrityTest` 时意外删除了 `Order.getAmount()` 断言并替换掉了无座 `TicketStatus.REFUNDED` 往返用例（详见第五节）。 |
| `previous-gate.log` | 上轮修复后 `checkstyle + testDebugUnitTest` 门禁 | **已复验通过**：本轮 `--rerun-tasks` 重跑含 `lintDebug` 均绿。 |

---

## 三、已穷举核对的公开入口与持久化路径

- **网关层**：[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java)（`createEscrowPayment`、`captureEscrowPayment`、`refund`、`closePayment`、`getEscrowAccountId`、`getEscrowBalance`、`findSession`）、[MockThirdPartyAuthGateway.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/gateway/MockThirdPartyAuthGateway.java)（`markEndpointUnreachable`、`restoreEndpoint`、`verifyIdentity`）。
- **映射与校验层**：[EntityMappers.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java)（全部 9 组 `toEntity`/`toDomain` 与编解码器）、[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java)、[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java)。
- **数据库与仓储层**：[TicketingRoomDatabase.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java)、[RoomTicketDatabase.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/RoomTicketDatabase.java)、[InMemoryTicketDatabase.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java)、[DaoCoreRepositories.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/DaoCoreRepositories.java)、[DaoGovernanceRepositories.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/DaoGovernanceRepositories.java)，以及全部 9 个 Room Entity 与 8 个 Room DAO（逐一比对 SQL `ORDER BY`/唯一索引与内存 DAO 一致性）。

---

## 四、本轮新增与残余发现清单

> 注：下文标注 **`已复现`** 的 5 项发现，均已在当前快照目录下基于已编译字节码（`app/build/intermediates/runtime_app_classes_jar/debug/bundleDebugClassesToRuntimeJar/classes.jar`）运行独立临时 Java 复现程序实测观察到实际输出，并在结束后立即删除临时目录，未改动仓库任何文件。

### 高优先级

#### 1. `PersistenceMutationGuards.isLockedEventContract` 未锁定 `PENDING_REVIEW` 同态更新与撤回，存在两步法篡改提审票价/容量/费率快照旁路
- **优先级**：高
- **证据等级**：`已复现`
- **位置**：[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L68-L80)（`isLockedEventContract`）、[L82-L101](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L82-L101)
- **触发输入条件**：
  1. 将 `E-REV` 配置为 `price=100.00`、`maxCapacity=50` 并通过 `submitForReview(PlatformRule.defaultRule(NOW))` 锁定 `commission=0.085, delay=0.05, cancel=0.15` 后以 `PENDING_REVIEW` 落库；
  2. 第一步：以 `Event.rehydrate` 保持 `status=PENDING_REVIEW`，将 `price` 改为 `999.00`、`maxCapacity` 改为 `10`、三大费率快照改为 `0 / 0 / 0.01`，调用 `eventRepository.save(...)`；
  3. 第二步：调用 `transitStatus(EventStatus.PUBLISHED)` 后再次 `eventRepository.save(...)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：`REPRO_1_PENDING_BYPASS: status=PUBLISHED price=999.00 cap=10 comm=0 delayRate=0 cancelRate=0.01`。因 `isLockedEventContract` 仅当 `prevStatus == PENDING_REVIEW && nextStatus == PUBLISHED` 返回 `true`，`PENDING_REVIEW -> PENDING_REVIEW` 与 `PENDING_REVIEW -> CANCELED` 直接绕过全部契约守卫，使被篡改的价格与 `0%` 抽成/推迟费率最终合法进入 `PUBLISHED`；此外，即使在一步 `PENDING_REVIEW -> PUBLISHED` 中，L86 仅禁止缩容（`next < prev`），允许在待审核通过时凭空扩容。
  - **预期**：对照 [Event.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/model/Event.java#L136-L169)，一旦活动进入 `PENDING_REVIEW`，在未退回 `REJECTED` 前，其 `price`、`maxCapacity`（要求严格相等而非仅 `>=`）、三大费率快照、时间表、实名配置与详情均已锁定，对 `PENDING_REVIEW -> PENDING_REVIEW`、`PENDING_REVIEW -> PUBLISHED`、`PENDING_REVIEW -> CANCELED`（以及审核驳回 `PENDING_REVIEW -> REJECTED` 本身）均应拦截核心契约字段篡改。
- **最小可区分回归断言建议**：
  - 单因子反例 1：对已持久化 `PENDING_REVIEW` 活动保持 `PENDING_REVIEW` 仅将 `price` 改为 `999.00` 调用 `eventRepository.save`，断言抛出 `RuleViolationException` 且库中价格仍为 `100.00`；
  - 单因子反例 2：对已持久化 `PENDING_REVIEW` 活动保持 `PENDING_REVIEW` 仅将 `commissionRateSnapshot` 改为 `0.00` 调用 `eventRepository.save`，断言抛出 `RuleViolationException` 且库中原费率未变；
  - 单因子反例 3：`PENDING_REVIEW -> PUBLISHED` 时仅将 `maxCapacity` 从 `50` 增大到 `60`，断言抛出 `RuleViolationException` 且库中仍为 `PENDING_REVIEW` 与 `maxCapacity=50`。

#### 2. `PersistenceMutationGuards.verifyEventUpdateMonotonicity` 允许 `PUBLISHED -> CANCELED` 伪造 `canceledFromPublished=false`，彻底逃避已发布活动取消违约金（`REQ-010`）
- **优先级**：高
- **证据等级**：`已复现`
- **位置**：[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L54-L101)
- **触发输入条件**：
  1. 持久化 `E-PUB-C` 处于 `PUBLISHED`（`price=100.00, maxCapacity=10, soldCount=0, eventDelayCount=0, accruedPenalty=0.00, cancelPenaltyRate=0.15`）；
  2. 通过 `Event.rehydrate` 构造同 `eventId` 的 `CANCELED` 对象，置 `canceledFromPublished=false`、`canceledSoldCount=0`、`accruedPenalty=Money.ZERO`（`EventSnapshot` 合法接受未发布撤回态），调用 `eventRepository.save(...)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：`REPRO_2_CANCEL_ZERO_PENALTY: status=CANCELED canceledFromPublished=false accruedPenalty=0.00`。`prev.canTransitTo(CANCELED)` 为 `true`，且 `accruedPenalty (0.00) >= prev (0.00)` 通过检查，原本应触发 `150.00` 取消违约金（`100 * 10 * 0.15`）的已发布活动被静默洗白为“未发布撤回、零违约金”。
  - **预期**：当 `prev.getStatus() == EventStatus.PUBLISHED && next.getStatus() == EventStatus.CANCELED` 时，持久化守卫必须强制校验：
    1. `next.isCanceledFromPublished()` 必须为 `true`；
    2. `next.calculateTriggeredPenalty()` 必须不低于 `prev.calculateTriggeredPenalty().add(prev.computeSingleCancellationPenalty())`（与 [Event.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/model/Event.java#L254-L260) 一致，防止绕过 `transitStatus` 逃避取消违约金）。
- **最小可区分回归断言建议**：
  - 单因子反例：对已持久化 `PUBLISHED` 活动（`soldCount=0`）尝试保存 `status=CANCELED, canceledFromPublished=false, accruedPenalty=0.00`，断言抛出 `RuleViolationException`，且随后查询数据库确认状态仍为 `PUBLISHED`、`canceledFromPublished=false`、`accruedPenalty=0.00`。

---

### 中优先级

#### 3. `PersistenceMutationGuards.verifyLockedEventContractUnchanged` 对 `PUBLISHED` 与终态（`FINISHED`/`CANCELED`）漏守多项核心锁定字段
- **优先级**：中
- **证据等级**：`已复现`
- **位置**：[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L82-L101)
- **触发输入条件**：
  1. **已发布活动（`PUBLISHED`）**：持久化 `requireRealName=true`、`thirdPartyAuthApi="https://auth.org.example/verify"`、`eventTime=NOW+5d`、`saleStartTime=NOW-1h` 的 `E-RN`；随后通过 `Event.rehydrate` 保持 `PUBLISHED`，将 `eventTime` 推迟至 `NOW+30d` 但保持 `eventDelayCount=0, accruedPenalty=0.00`（绕过推迟违约金），同时关闭 `requireRealName=false` 并篡改 `saleStartTime`、`title` 与 `informedConsentText`，调用 `eventRepository.save(...)`；
  2. **已完结活动（`FINISHED`）**：将 `E-RN` 转为 `FINISHED` 后，通过 `Event.rehydrate` 将 `maxCapacity` 从 `10` 扩容至 `500`、修改 `eventTime` 为 `NOW+40d` 并保存；
  3. **已取消活动（`CANCELED`, `canceledFromPublished=true`, `canceledSoldCount=6`）**：通过 `Event.rehydrate` 将 `canceledSoldCount` 清零为 `0` 并保存。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：三项篡改全部静默覆盖数据库成功：
    - `REPRO_3A_PUBLISHED_TAMPER: eventTime=2026-12-31T12:00 delayCount=0 penalty=0.00 requireRealName=false consent=SilentNewConsent`
    - `REPRO_3B_FINISHED_EXPAND: status=FINISHED maxCap=500 eventTime=2027-01-10T12:00`
    - `REPRO_3C_CANCELED_SOLD_ZEROED: canceledSoldCount=0`
  - **预期**：严格对齐 [Event.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/model/Event.java) 的合法写路径：
    - `PUBLISHED`：锁定 `title`、`saleStartTime`、`requireRealName`、`thirdPartyAuthApi`、`detail` 不可变；`eventTime` 不可前移，且若 `next.eventTime.isAfter(prev.eventTime)` 则必须满足 `next.eventDelayCount > prev.eventDelayCount` 且 `next.accruedPenalty >= prev.accruedPenalty + prev.computeSingleDelayPenalty()`；
    - `FINISHED` / `CANCELED` 终态：除允许超时关单/取消退票递减 `reservedCount`（`CANCELED` 另允许递减 `soldCount`）外，`maxCapacity`、`eventTime`、`eventDelayCount`、`accruedPenalty`、`canceledFromPublished`、`canceledSoldCount`（以及 `FINISHED` 的 `soldCount`）均须严格冻结不得再增改。
- **最小可区分回归断言建议**：
  - 分别对 `PUBLISHED`（仅改 `eventTime` 而不增 `delayCount`、仅关闭 `requireRealName`）、`FINISHED`（仅增大 `maxCapacity`）、`CANCELED`（仅篡改 `canceledSoldCount`）编写单因子反例，断言抛出 `RuleViolationException` 并断言原库记录未变。

#### 4. `MockEscrowPaymentGateway.refund` 合成默认交易号 `"SETTLED-" + orderId` 未校验跨订单唯一性，可与既有已捕获订单共享同一 `transactionId`
- **优先级**：中
- **证据等级**：`已复现`
- **位置**：[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L249-L263)
- **触发输入条件**：
  1. `createEscrowPayment("O-1", 100.00, expires)` $\rightarrow$ `captureEscrowPayment("O-1", "SETTLED-O-2")`（合法非空交易号，映射表记录 `"SETTLED-O-2" -> "O-1"`）；
  2. `createEscrowPayment("O-2", 60.00, expires)` $\rightarrow$ `closePayment("O-2")` $\rightarrow$ `refund("O-2", 60.00)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：`REPRO_4_ESCROW_TXN_COLLISION: O-1.txn=SETTLED-O-2 O-2.txn=SETTLED-O-2 same=true`。L252 使用 `orderIdByTransactionId.putIfAbsent(effectiveTxn, cleanOrderId)` 静默吞掉了键冲突，导致两个不同订单在 `sessions` 中绑定了完全相同的 `transactionId`，破坏跨订单交易号唯一性不变式。
  - **预期**：当 `existing.transactionId == null` 需要合成内部结算流水号时，应确保生成的流水号不在 `orderIdByTransactionId` 中被其他订单占用（例如校验冲突或添加递增防重后缀再写入 `orderIdByTransactionId`），保证任意两笔不同订单的 `transactionId` 严格互异。
- **最小可区分回归断言建议**：
  - 先对 `O-1` 捕获 `transactionId = "SETTLED-O-2"`，再对 `CLOSED` 态 `O-2` 执行全额 `refund("O-2", Money.of("60.00"))`，断言两笔订单快照的 `getTransactionId()` 均非空且互不相等（或冲突按明确规则处理且不静默重复）。

---

### 低优先级

#### 5. `PersistenceMutationGuards.verifyTicketUpdateMonotonicity` 允许 `WAITLISTING -> REFUNDED` 凭空注入伪造座位号与二维码
- **优先级**：低
- **证据等级**：`已复现`
- **位置**：[PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L178-L193)
- **触发输入条件**：
  1. 对已付款 `WAITLIST` 订单 `O-WL` 持久化 `Ticket.createWaitlisting("T-WL", ...)`（`status=WAITLISTING, seatNumber=null, qrCode=null`）；
  2. 通过 `Ticket.rehydrate` 构造同 `ticketId` 的 `REFUNDED` 票并填入 `seatNumber="FAKE-01", qrCode="QR-FAKE-01"`，调用 `ticketRepository.save(...)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：`REPRO_5_WL_REFUND_CREDS: status=REFUNDED seat=FAKE-01 qr=QR-FAKE-01`。因为 `prev.getSeatNumber() == null` 跳过了 L180 校验，且 `WAITLISTING.canTransitTo(REFUNDED)` 为 `true`，一张从未分配座位与二维码的候补票在直接退票时被非法写入了伪造凭证。
  - **预期**：仅当从 `WAITLISTING` 转向 `UNUSED`（候补递补成功）时允许从 `null` 写入 `seatNumber`/`qrCode`；从 `WAITLISTING` 直接转向 `REFUNDED` 或 `WAITLIST_REFUNDED` 时，`next.getSeatNumber()` 与 `next.getQrCode()` 必须仍为 `null`。
- **最小可区分回归断言建议**：
  - 对已落库 `WAITLISTING` 票尝试保存 `status=REFUNDED` 且带 `seatNumber="FAKE-01", qrCode="QR-FAKE-01"`，断言抛出 `RuleViolationException` 且原记录仍为 `WAITLISTING`、座位与二维码均为 `null`。

---

## 五、测试断言退化、测试遮蔽与覆盖审查

### 1. 发现 2 处断言退化（`源码核对`）
- **位置**：[changes.patch](file:///tmp/ticket-review-ld6moy7b/evidence/changes.patch#L1150-L1172) / [EntityMapperAndIntegrityTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java#L247-L277)
- **具体退化**：
  1. `Order` 往返循环中，原断言 `assertEquals(original.getAmount(), restored.getAmount())` 被删除并替换为 `assertEquals(original.getCreatedAt(), restored.getCreatedAt())`（且 `Order.getMode()`、`getExpiresAt()`、`getUserId()`、`getEventId()` 亦未断言；同方法内 `Ticket.getPaidAmount()` 亦未断言）。
  2. `Ticket` 往返循环中，`hasSeat` 将 `TicketStatus.REFUNDED` 从 `false` 改为 `true`，虽补上了“带座正常退票”往返，却**丢失了“未配座候补票退票（`REFUNDED` 且 `seatNumber=null, qrCode=null`）”的合法态往返覆盖**。建议将有座 `REFUNDED` 与无座 `REFUNDED` 作为两个独立往返用例同时保留。

### 2. 测试遮蔽排查（`源码核对`）
- 逐一检查 [EntityMapperAndIntegrityTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java)、[RepositoryAndGatewayTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java)、[RepositoryRoundOneAuditRegressionTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryRoundOneAuditRegressionTest.java) 中全部 `assertThrows` 反例：**在当前代码下未发现多因子互相遮蔽**。
- **前瞻防遮蔽提示（`源码核对`）**：[RepositoryRoundOneAuditRegressionTest.java](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryRoundOneAuditRegressionTest.java#L333-L346) 的 `tamperedPrice` 测试用例与种子活动 `E-PUB`（[L370-L378](file:///tmp/ticket-review-ld6moy7b/app/src/test/java/com/courseproj/ticketing/infra/RepositoryRoundOneAuditRegressionTest.java#L370-L378)）除 `price` 不同外，`detail`（`"Desc"` vs `"Main Show live performance"`）和 `imageUrls` 也不同。在修复发现 #3 加入 `detail` 不可变校验后，须先将 `tamperedPrice` 的 `detail` 与种子对齐，否则会演变为多因子遮蔽。

### 3. 剩余回归断言覆盖盲区（`源码核对`）
- [PersistenceMutationGuards.java](file:///tmp/ticket-review-ld6moy7b/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java) 已实现但当前单测未直接覆盖的分支：
  - `Order` 逆向状态跃迁（如 `CLOSED -> PAID`、`REFUNDED -> PAID`）；
  - `Event` 在 `PUBLISHED` 下缩减 `maxCapacity`、`FINISHED -> PUBLISHED` 逆向流转；
  - `Participant.registeredAt` 篡改拦截；
  - `Ticket` 绑定 `CLOSED` 订单拦截；
  - `EntityMappers` 定长 29 位时间戳格式（如 `NOW` 格式化为 `"2026-12-01T12:00:00.000000000"`，与带 50ms/100ms 时间戳同库排序）的直接断言。

---

## 六、规则待确认

本轮无新增规则待确认项；以下既有项继续保持克制、不强行硬编码：
1. **`PaymentGateway.refund` 在已支付会话上允许 `0.00` 及 `CREATED` 态正数退款惰性入账语义**（与上轮 `previous-self-review.md` 第四节一致，待 M5 `TicketOrderService` 集成时最终对齐调用约定）。
2. **M1 遗留的两项纯业务策略口径**（未发布草稿撤回是否计收违约赔偿、0.01 元极端微额票池舍入下限）在 M2 层均未硬编码为断言。

AUDIT_COMPLETE
