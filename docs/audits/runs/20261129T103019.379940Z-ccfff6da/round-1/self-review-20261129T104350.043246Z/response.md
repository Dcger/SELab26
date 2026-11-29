# M2 存储与网关模块独立替代复审报告（第 1/2 轮 · Coding Agent Self-Review）

因 `gpt-6.2-astra` CLI 本轮触发配额上限跳过，当前 coding agent 严格依据 `.agents/skills/audit-ticketing-module/SKILL.md` 六步法及根目录 `AGENTS.md`，结合同轮 `round-1/agy.md` 初审报告对基线 `812abc63de2f90aa987b50725e42058883a0ff9b..a80bf2b` 的全部 30 个变更文件执行独立复审。

---

## 一、提交基线与门禁复核

- **基线范围**：`812abc63de2f90aa987b50725e42058883a0ff9b` $\rightarrow$ `a80bf2b`（共 30 个文件，涵盖 `gateway/*`、`infra/db/**`、`infra/*Test.java` 及最小支撑常量/异常构造器）。
- **门禁与纯度核验（`已复现`）**：本地实测 `./gradlew checkstyle testDebugUnitTest lintDebug` 全部通过（30/30 单测通过，Checkstyle 0 错误，Lint 0 错误）；`repository/` 与 `gateway/` 下零 `android.*` / `androidx.*` 导入；全部 9 张 Room `@Entity` 表与 `MockThirdPartyAuthGateway` 零真实姓名与身份证号列。

---

## 二、对 `round-1/agy.md` 初审结论的逐条复核与校正

| `agy.md` 编号 | 复审结论 | 独立核验补充与边界校正 |
| :--- | :--- | :--- |
| **#1（高）** `MockEscrowPaymentGateway.refund` 在 `CLOSED`/`CREATED` 上虚增余额与 `0.00` 锁死 | **确认（`已复现`）** | `CLOSED` 会话仅允许 `Corner Case #11` 延迟回调触发的 **100% 全额退款**（`refundAmount.equals(orderAmount)`，托管余额净变化 `0.00`）；`CREATED` 未入账会话严禁 `0.00` 退款虚增余额。 |
| **#2（高）** `Ticket` / `WaitlistEntry` 允许绑定未付款（`PENDING`/`CLOSED`）或模式不匹配订单 | **确认并细化（`源码核对`）** | 需注意候补递补链路：`OrderMode.BUY` 严禁关联 `WAITLISTING`/`WAITLIST_REFUNDED` 门票；而 `OrderMode.WAITLIST` 在递补后合法转为 `UNUSED -> CHECKED_IN/EXPIRED/REFUNDED`，故 `WAITLIST` 模式允许关联全部 6 种票态（前提是订单已 `PAID` 或退票态下 `PAID`/`REFUNDED`）。 |
| **#3（高）** 持久化更新入口缺少状态机前向单调性与已签发凭证/已发布价格容量不可变守卫 | **确认并补充（`源码核对`）** | 除 `PUBLISHED`/`FINISHED`/`CANCELED` 外，`PENDING_REVIEW -> PUBLISHED` 审核通过时同样不得篡改提审已锁定的 `price`、`maxCapacity` 与三大费率快照；逆向状态跳转统一抛出 `InvalidStateTransitionException`，字段篡改抛出 `RuleViolationException`。 |
| **#4（中）** `createEscrowPayment` 对非 `CREATED` 会话幂等放行 & `captureEscrowPayment` 跨订单复用 `transactionId` | **确认（`源码核对`）** | `createEscrowPayment` 仅当 `existing.status == CREATED` 且同参时幂等返回；`captureEscrowPayment` 须全局校验 `transactionId` 未被其他 `orderId` 占用。 |
| **#5（中）** `validateCommentInsert` 未校验作者角色必须为 `PARTICIPANT` | **确认（`源码核对`）** | 补齐 `UserRole.PARTICIPANT` 校验可从存储层彻底封死组织方/管理员冒充发评（`REQ-001` / `REQ-013`）。 |
| **#6（中）** `InMemoryTicketDatabase.runWithRollback` 嵌套事务吞异常语义与 Room SQLite 不一致且存在 $O(N^2)$ 快照复制 | **确认（`源码核对`）** | 采用 `txDepth` + `txRollbackOnly`：仅在 `txDepth == 0` 拍顶层快照；任一内层事务异常退出即置 `txRollbackOnly = true`；顶层退出时若 `txRollbackOnly` 为真即使异常被外层吞掉也强制恢复快照并抛 `RuleViolationException`。 |
| **#7（中）** `EntityMappers.toDomain(UserEntity)` 未拒绝跨角色污染列 | **确认（`源码核对`）** | 对四类角色分别校验非本角色专属列必须为 `null`/`0`，否则抛 `ValidationException`。 |
| **#8（低）** `EventDao.findByStatus` 与内存实现 `event_time IS NULL` 排序方向相反 | **确认（`源码核对`）** | 统一采用 `CASE WHEN event_time IS NULL THEN 1 ELSE 0 END, event_time ASC, event_id ASC` 与 `nullsLast` 对齐。 |
| **#9（低）** `validateUserUpsert` 未防止 `Organizer.delayCount` 回退、`Participant.registeredAt` 篡改与 `realNameVerified` 降级 | **确认（`源码核对`）** | 在 `existingById != null` 分支补齐上述三项单调/不可变守卫。 |
| **#10（低）** `MockThirdPartyAuthGateway` 域名大小写断联不一致 & `orders.transaction_id` 跨订单唯一性缺失 | **确认（`源码核对`）** | 将 URI scheme/host 归一化为小写后存入 `unreachableEndpoints`；在 `OrderEntity` 增加 `@Index(value = {"transaction_id"}, unique = true)` 并在 `OrderDao`/`validateOrderUpsert` 拦截跨订单重复 `transactionId`。 |
| **第 5 节测试盲区** 主键级 `equals` 伪全字段断言、复杂态往返缺口、失败后原状态保持断言与 `executeInTransaction` 覆盖缺口 | **全部确认（`源码核对`）** | 将在 `EntityMapperAndIntegrityTest` 与 `RepositoryAndGatewayTest` 补齐逐字段断言、全状态往返与失败后原记录未变断言。 |

---

## 三、独立排查新增发现（`agy.md` 未覆盖）

### S-1. ISO-8601 变长时间戳字符串导致 SQLite 字典序 `ORDER BY` 在秒/纳秒混排时潜在失序
- **优先级**：中
- **证据等级**：`源码核对`
- **位置**：[EntityMappers.java](file:///home/dcger/CourseProj/软件工程/01/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java#L494-L505)、[AuditLogDao.java](file:///home/dcger/CourseProj/软件工程/01/app/src/main/java/com/courseproj/ticketing/infra/db/dao/AuditLogDao.java#L22)、[OrderDao.java](file:///home/dcger/CourseProj/软件工程/01/app/src/main/java/com/courseproj/ticketing/infra/db/dao/OrderDao.java#L31-L36)、[CommentDao.java](file:///home/dcger/CourseProj/软件工程/01/app/src/main/java/com/courseproj/ticketing/infra/db/dao/CommentDao.java#L21-L22)
- **触发输入条件**：同一场次或审计表中同时存入整分时间 `LocalDateTime.of(2026, 12, 1, 12, 0, 0)`（`toString()` 输出 `"2026-12-01T12:00"`，长度 16）与同分带纳秒/秒时间 `LocalDateTime.of(2026, 12, 1, 12, 0, 0, 500_000_000)`（输出 `"2026-12-01T12:00:00.5"`）或不同毫秒位数时间，在 SQLite `ORDER BY created_at` / `timestamp DESC` 字符串字典序比较。
- **实际结果 vs 预期结果**：`LocalDateTime.toString()` 会省略 `:00` 秒及尾随零纳秒，导致定长性缺失（如 `"2026-12-01T12:00:00.1"` 与 `"2026-12-01T12:00:00.09"` 虽按小数位对齐，但整分省略 `:00` 与符号扩展年份会破坏 SQLite 纯文本索引顺序的一致性）。预期在 `EntityMappers` 统一采用固定精度格式器 `uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS` 输出定长字符串，解析时兼容标准 ISO-8601 与定长格式，确保 SQLite 字典序与 `LocalDateTime` 时序严格同构。
- **最小可区分回归断言建议**：混存整分时间戳（`12:00:00`）、带秒时间戳（`12:00:00.050`、`12:00:00.100`）的审计日志与评论，验证往返后纳秒无损且按时间排序严格精确。

### S-2. `Comment` 与 `EventSettlement` 落库未校验关联 `Event` 生命周期前置状态
- **优先级**：中（消解 `agy.md` 规则待确认 #2）
- **证据等级**：`源码核对`
- **位置**：[PersistenceIntegrityValidator.java](file:///home/dcger/CourseProj/软件工程/01/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L260-L295)
- **触发输入条件**：对仍处于 `PUBLISHED`（尚未完结）的活动直接调用 `commentRepository.save(...)` 或 `settlementRepository.saveSettlement(...)`。
- **实际结果 vs 预期结果**：依据已确认需求 `REQ-013`（事后发表评论，活动前禁止抢评，`AC-21`）与 `REQ-014`/`SettlementService` 契约（仅已完结 `FINISHED` 或已取消 `CANCELED` 活动可清算），非终态活动绝无合法的评论或结算单落库场景。在 `validateCommentInsert` 强制要求 `event.status == FINISHED`、在 `validateSettlementInsert` 强制要求 `event.status in {FINISHED, CANCELED}`（违规抛 `InvalidStateTransitionException`），可实现存储层与服务层纵深防御一致。
- **最小可区分回归断言建议**：对 `PUBLISHED` 活动单因子调用 `commentRepository.save` 与 `settlementRepository.saveSettlement` 分别断言抛 `InvalidStateTransitionException` 且未落库；转为 `FINISHED`/`CANCELED` 后保存成功。

### S-3. `RoomTicketDatabase.from(null)` 与 `TransactionManager` 空入参防御未被单测覆盖
- **优先级**：低
- **证据等级**：`源码核对`
- **位置**：[RoomTicketDatabase.java](file:///home/dcger/CourseProj/软件工程/01/app/src/main/java/com/courseproj/ticketing/infra/db/RoomTicketDatabase.java#L121-L147)
- **触发输入条件**：调用 `RoomTicketDatabase.from(null)`、`transactionManager().executeInTransaction(null)`、`transactionManager().runInTransaction(null)`。
- **实际结果 vs 预期结果**：源码虽有 `requireNonNull` 防御，但单测零覆盖。应补充单因子 `ValidationException` 断言。

---

## 四、待确认业务口径核对

- 对 `agy.md` 提出的 `PaymentGateway.refund` 零金额问题：在 `PAID` 会话上保留 `0.00 <= refundAmount <= orderAmount`（以兼容 `M1` `PlatformRule` 允许配置最高 `1.00` 即 100% 退票扣费率的既有契约），同时在未入账 `CREATED` 会话强制 `refundAmount > 0.00`、在超时 `CLOSED` 会话强制 `refundAmount.equals(orderAmount)`，即可在不预设新业务限制的前提下彻底消除余额虚增与锁死漏洞。
- M1 遗留的两项业务待确认口径继续保持不硬编码断言。

AUDIT_COMPLETE
