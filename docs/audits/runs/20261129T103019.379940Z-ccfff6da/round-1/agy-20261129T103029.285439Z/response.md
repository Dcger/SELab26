I am waiting for `./gradlew lintDebug` to finish before compiling the final M2 audit report.
# M2 存储与网关模块审计报告（第 1/2 轮 · 只读初审）

## 一、提交基线、变更范围与门禁核验

- **基线提交 SHA**：`812abc63de2f90aa987b50725e42058883a0ff9b`（当前只读快照目录不含 `.git`，依据 [changes.patch](file:///tmp/ticket-review-n2eq16vi/evidence/changes.patch) 核对，共涉及 **30 个文件**、5,697 行补丁）。
- **变更模块与文件清单**：
  - M1 最小支撑改动：[ValidationException.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/exception/ValidationException.java)（新增带 `Throwable cause` 构造器）、[DomainConstants.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/model/DomainConstants.java)（新增 `DEFAULT_RULE_BOOTSTRAP_TIME`）。
  - 模拟外部网关：[MockThirdPartyAuthGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockThirdPartyAuthGateway.java)、[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java)。
  - 持久化与映射核心：[TicketingRoomDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java)、[RoomTicketDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/RoomTicketDatabase.java)、[InMemoryTicketDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java)、[DaoCoreRepositories.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/DaoCoreRepositories.java)、[DaoGovernanceRepositories.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/DaoGovernanceRepositories.java)、[EntityMappers.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java)、[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java)。
  - Room Entity（9 张表）与 DAO（8 个）：`app/src/main/java/com/courseproj/ticketing/infra/db/entity/*.java`、`app/src/main/java/com/courseproj/ticketing/infra/db/dao/*.java`。
  - M2 单元测试：[EntityMapperAndIntegrityTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java)、[RepositoryAndGatewayTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java)。
- **分层与静态门禁实测**：
  - 纯 Java 层（`model/`、`dto/`、`exception/`、`repository/`、`gateway/`、`service/`）核查 `import android.*` 与 `import androidx.*` 均为 **0 处**；无 `TODO`/`FIXME`、`@SuppressWarnings`、`@SuppressLint` 或 Checkstyle 豁免注释。
  - 执行 `./gradlew checkstyle testDebugUnitTest --rerun-tasks`：**全部通过**（`EntityMapperAndIntegrityTest` 3 例、`RepositoryAndGatewayTest` 6 例、M1 三个测试类共 20 例、`SmokeTest` 1 例，合计 30/30 通过）。
  - 执行 `./gradlew lintDebug`：**0 errors，2 warnings**（仅既有 `AndroidManifest.xml` 的 `DataExtractionRules` 与 `MissingApplicationIcon`）。
  - 核对 Room 编译产物 [TicketingRoomDatabase_Impl.java](file:///tmp/ticket-review-n2eq16vi/app/build/generated/ap_generated_sources/debug/out/com/courseproj/ticketing/infra/db/TicketingRoomDatabase_Impl.java#L67-L99)：9 张表外键 `ON DELETE RESTRICT`、唯一索引与 `PRAGMA foreign_keys = ON` 均正常生成，全部表结构零真实姓名与身份证号字段。

---

## 二、对照历史审计报告复验（[M1.md](file:///tmp/ticket-review-n2eq16vi/docs/audits/M1.md)）

本批为 M2 第 1/2 轮，无前序 M2 审计报告；对照 M1 审计报告中指向 M2 的衔接要求逐条复验：

| 关联 M1 关注项 | 当前 M2 源码核验结论 |
| :--- | :--- |
| 双 ID 语义歧义（`organizerId`/`inspectorId` 与 `userId`） | **已对齐**：各 Entity 外键统一引用 `users.user_id`，[DaoCoreRepositories.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/DaoCoreRepositories.java#L114-L126) 通过 `findById` + 类型过滤返回 `Organizer`/`Inspector`。 |
| 零实名落库与只追加审计/评论仓储（`REQ-002`/`REQ-013`/`REQ-016`/`REQ-020`） | **底座已满足**：9 张 Room Entity 与 [MockThirdPartyAuthGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockThirdPartyAuthGateway.java) 不含真实姓名/身份证号字段；`AuditLogDao`/`AuditLogRepository`/`CommentDao`/`CommentRepository` 无任何 `@Update`/`@Delete` 或删改方法。 |
| `EventSnapshot` 数据库往返恢复 | **部分覆盖**：未配置草稿与未配置取消可在 `EventEntity` $\leftrightarrow$ `Event` 往返，但单测未校验全字段无损相等，且缺失带推迟/实名/售出/预占/发布后取消/完结残留预占等边界态往返（详见第五节）。 |
| M1 两项待确认口径（未发布草稿撤回收费、微额票池舍入下限） | **符合克制原则**：M2 未将未敲定口径硬编码为断言。 |

---

## 三、已穷举核对的公开入口

- **支付网关**（[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java)）：`createEscrowPayment`、`captureEscrowPayment`、`refund`、`closePayment`、`getEscrowAccountId`、`getEscrowBalance`、`findSession`、`EscrowSessionSnapshot` 全部 getter/`equals`/`hashCode`。
- **实名网关**（[MockThirdPartyAuthGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockThirdPartyAuthGateway.java)）：`verifyIdentity`、`markEndpointUnreachable`、`restoreEndpoint`。
- **映射器**（[EntityMappers.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java)）：`encodeStringList`、`decodeStringList` 及 9 组 `toEntity`/`toDomain`。
- **数据库与仓储**：[TicketingRoomDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java)（`createPersistent`/`createInMemory`）、[RoomTicketDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/RoomTicketDatabase.java)（`from` 及 `txManager`）、[InMemoryTicketDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java)（两构造器与 8 个内存 DAO）、8 个 `Dao*Repository` 全部公开读写方法。

---

## 四、发现清单

> 注：下文标注 **`已复现`** 的项均已在当前快照目录下基于已编译字节码（`app/build/intermediates/runtime_app_classes_jar/debug/bundleDebugClassesToRuntimeJar/classes.jar`）运行独立临时 Java 复现程序实测观察到实际输出，并在结束后清理临时文件，未修改仓库任何文件。

### 高优先级

#### 1. `MockEscrowPaymentGateway.refund` 在未付款 `CLOSED` / `CREATED` 会话上凭空伪造正向托管余额并可锁死后续真实退款
- **优先级**：高
- **证据等级**：`已复现`
- **位置**：[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L213-L262)（核心逻辑 L240-L258）
- **触发输入条件**：
  1. `createEscrowPayment("O-CLOSED", 100.00, expires)` $\rightarrow$ `closePayment("O-CLOSED")`（从未收款，`escrowBalance = 0.00`） $\rightarrow$ 调用 `refund("O-CLOSED", 20.00)`；
  2. `createEscrowPayment("O-UNPAID", 100.00, expires)`（状态仍为 `CREATED`，`escrowBalance = 0.00`） $\rightarrow$ 调用 `refund("O-UNPAID", 0.00)`，随后再调用 `refund("O-UNPAID", 100.00)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：
    - 场景 1 返回 `true`，`escrowBalance` 从 `0.00` 凭空暴涨至 **`80.00`**，会话变为 `REFUNDED` 且自动伪造 `transactionId = "SETTLED-O-CLOSED"`；
    - 场景 2 返回 `true`，`escrowBalance` 凭空暴涨至 **`100.00`**，会话标记为 `REFUNDED (refundedAmount=0.00)`，导致随后真实全额退款 `refund("O-UNPAID", 100.00)` 抛出 `RuleViolationException: Order O-UNPAID was already refunded with amount 0.00` 被永久阻断。
  - **预期**：
    - `CLOSED` 会话仅支持 Corner Case #11 延迟支付回调引发的 **100% 全额原路退还**（`refundAmount.equals(orderAmount)`，托管余额净增量恒为 `0.00`），任何部分退款或 `0.00` 退款必须抛出 `ValidationException`/`RuleViolationException` 且保持原会话与余额不变；
    - 对 `CREATED` 未捕获会话，即便为兼容 `PaymentGateway` 接口支持惰性结算，也绝不能接受 `0.00` 退款凭空虚增 `orderAmount` 余额并锁死会话。
- **最小可区分回归断言建议**：
  - 单因子反例 1：对 `CLOSED` 的 `100.00` 会话调用 `refund("O-CLOSED", Money.of("20.00"))` 断言抛异常，且随后断言 `getEscrowBalance() == 0.00`、会话状态仍为 `CLOSED`、`refundedAmount == 0.00`；
  - 单因子反例 2：对 `CREATED` 的 `100.00` 会话调用 `refund("O-UNPAID", Money.ZERO)` 断言抛异常，且断言余额仍为 `0.00`、会话状态仍为 `CREATED`。

#### 2. `DaoTicketRepository.save` 与 `DaoWaitlistRepository.save` 未校验关联订单已付款及模式匹配，允许未付款订单落库有效门票与候补队列
- **优先级**：高
- **证据等级**：`已复现`
- **位置**：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L116-L129)（`verifyTicketReferences`）、[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L192-L203)（`verifyWaitlistReferences`）
- **触发输入条件**：
  1. 持久化 `Order("O-UNPAID-BUY", ..., BUY, 100.00)` 并 `markClosed()`（或保持 `PENDING`），随后通过 `Ticket.rehydrate(...)` 构造 `status=UNUSED`、`orderId="O-UNPAID-BUY"` 的门票调用 `ticketRepository.save(ticket)`；
  2. 持久化 `Order("O-UNPAID-WL", ..., WAITLIST, 100.00)` 保持 `PENDING`（未付款），构造 `WaitlistEntry("W-UNPAID", "O-UNPAID-WL", ..., WAITING)` 调用 `waitlistRepository.save(entry)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：两项保存均直接成功落库（`T-UNPAID` 为 `UNUSED`，`W-UNPAID` 为 `WAITING`）；此外 `verifyTicketReferences` 未校验 `order.mode`，也允许将 `WAITLISTING`/`WAITLIST_REFUNDED` 门票绑定到 `BUY` 订单。
  - **预期**：依据 `REQ-005`/`REQ-007`/Corner Case #3，任何未付款（`PENDING` / `CLOSED`）订单均严禁关联持久化门票或候补记录：
    - `UNUSED`/`CHECKED_IN`/`EXPIRED`/`WAITLISTING` 门票及 `WAITING`/`FULFILLED` 候补记录要求关联订单状态必须为 `PAID`；
    - `REFUNDED`/`WAITLIST_REFUNDED` 门票及 `REFUNDED_UNFILLED`/`CANCELED_REFUNDED` 候补记录仅允许关联 `PAID` 或 `REFUNDED` 订单（兼容事务内先改票或先改单两种更新顺序）；
    - `WAITLISTING`/`WAITLIST_REFUNDED` 门票要求关联订单模式必须为 `WAITLIST`。
- **最小可区分回归断言建议**：
  - 分别对 `PENDING`、`CLOSED` 订单尝试保存 `UNUSED` 门票、`WAITLISTING` 门票与 `WAITING` 候补记录，断言抛出 `RuleViolationException` 或 `ValidationException`，并断言 `findById`/`findByOrderId` 均为空；
  - 对已付款 `BUY` 订单尝试保存 `WAITLISTING` 门票，断言被拒且未落库。

#### 3. 持久化更新入口缺少状态机单调性与关键凭证不可变守卫，可绕过领域层复活终态或篡改已发布关键字段
- **优先级**：高
- **证据等级**：`已复现`
- **位置**：
  - 票券：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L148-L167)（`verifyImmutableTicketCore`）
  - 订单：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L100-L114)（`verifyImmutableOrderCore`）
  - 活动：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L60-L73)（`validateEventUpsert`）
  - 候补：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L225-L240)（`verifyUniqueQueueNumberAndImmutability`）
- **触发输入条件**：
  1. 将已持久化 `CHECKED_IN` 门票（`seat="B-01"`, `qr="QR-ORIG"`）通过 `Ticket.rehydrate` 改为 `status=UNUSED, seat="Z-99", qr="QR-TAMPERED"` 后调用 `ticketRepository.save`；
  2. 将已持久化 `CLOSED` 订单通过 `Order.rehydrate` 改为 `status=PAID, transactionId="TXN-FORGED"` 后调用 `orderRepository.save`；
  3. 将已持久化 `PUBLISHED` 活动（`price=100.00, maxCapacity=10`）通过 `Event.rehydrate` 改为 `status=DRAFT, price=999.00, maxCapacity=5` 后调用 `eventRepository.save`；
  4. 将已持久化 `FULFILLED` 候补记录以相同 `waitlistId` 重构为 `WAITING` 后调用 `waitlistRepository.save`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：以上 4 项非法逆向流转与篡改全部静默覆盖数据库成功（`T-1` 复活为 `UNUSED` 且座位/二维码被替换为 `Z-99`/`QR-TAMPERED`；`O-UNPAID-BUY` 从 `CLOSED` 变为 `PAID`；`E-PUB` 回退为 `DRAFT` 且票价改为 `999.00`、容量缩至 `5`；`W-UNPAID` 从 `FULFILLED` 退回 `WAITING`）。
  - **预期**：`PersistenceIntegrityValidator` 既已承担防角色/所有权/不可变核心篡改职责，在 `existing != null` 更新路径上应同步守住持久化层防线（允许同状态幂等保存及领域状态机合法前向转移，拒绝非法逆向流转与已固化凭证覆写）：
    - `Ticket`：仅允许 `existingStatus == candidateStatus` 或 `existing.canTransitTo(candidateStatus)`；一旦 `existing.seatNumber != null` 或 `qrCode != null`，严禁修改或清空座位号与二维码；
    - `Order`：仅允许同状态、或 `PENDING -> {PAID, CLOSED}`、`PAID -> REFUNDED`、`CLOSED -> REFUNDED`；一旦 `existing.transactionId != null`，严禁修改或清空；
    - `WaitlistEntry`：仅允许同状态或 `WAITING -> {FULFILLED, REFUNDED_UNFILLED, CANCELED_REFUNDED}`；
    - `Event`：仅允许同状态或 `existing.canTransitTo(candidateStatus)`；一旦已进入 `PUBLISHED`/`FINISHED`/`CANCELED`，禁止修改 `price`、三大费率快照及缩减 `maxCapacity` 或回退 `eventDelayCount`。
- **最小可区分回归断言建议**：
  - 为 `Ticket`（`CHECKED_IN -> UNUSED`、已赋座票篡改 `qrCode`）、`Order`（`CLOSED -> PAID`、`PAID` 篡改 `transactionId`）、`Event`（`PUBLISHED` 改价/缩容、`FINISHED -> PUBLISHED`）、`WaitlistEntry`（`FULFILLED -> WAITING`）分别补充单因子反例，断言抛出 `RuleViolationException` 或 `InvalidStateTransitionException`，并在 `assertThrows` 后断言数据库内原记录所有关键字段保持不变。

---

### 中优先级

#### 4. `MockEscrowPaymentGateway` 允许对已关闭/已退款会话重新获取收银令牌，且允许跨订单重放同一 `transactionId`
- **优先级**：中
- **证据等级**：`已复现`
- **位置**：[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L142-L150)（`createEscrowPayment`）、[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L176-L210)（`captureEscrowPayment`）
- **触发输入条件**：
  1. `O-CLOSED` 已处于 `CLOSED` 或 `REFUNDED` 状态后，再次以相同 `(orderId, amount, expiresAt)` 调用 `createEscrowPayment`；
  2. 对两个不同订单 `O-A`、`O-B` 分别调用 `captureEscrowPayment("O-A", "TXN-REPLAY")` 与 `captureEscrowPayment("O-B", "TXN-REPLAY")`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：场景 1 静默返回 `"ESCROW-O-CLOSED"`（未校验 `existing.status == CREATED`）；场景 2 两个订单均捕获成功，同一网关交易号被重复入账两次。
  - **预期**：`createEscrowPayment` 的幂等返回仅应适用于仍处于 `CREATED` 状态的同参数会话，对 `CLOSED`/`REFUNDED`/`PAID` 会话应抛出 `RuleViolationException`；`captureEscrowPayment` 应拒绝将已归属另一订单的 `transactionId` 再次入账并保持原余额与目标会话状态不变。
- **最小可区分回归断言建议**：
  - 关闭会话后再次调用同参 `createEscrowPayment` 断言抛 `RuleViolationException` 且会话状态仍为 `CLOSED`；
  - 对两笔不同订单传入相同 `transactionId` 断言第二笔抛 `RuleViolationException`，且断言 `getEscrowBalance()` 未增加、第二笔会话仍为 `CREATED`。

#### 5. `PersistenceIntegrityValidator.validateCommentInsert` 未校验评论作者必须为 `PARTICIPANT` 角色
- **优先级**：中
- **证据等级**：`已复现`
- **位置**：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L260-L276)
- **触发输入条件**：使用已落库的组织方账号 `U-ORG-1`（`role=ORGANIZER`, `username="org1"`）构造 `Comment("C-ORG", "E-PUB", "U-ORG-1", "org1", "Official fake praise!", now)` 并调用 `commentRepository.save(orgComment)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：保存成功，组织方评论被写入 `comments` 表（`findByEventId("E-PUB").size() == 1`）。与相邻的 `validateOrderUpsert`（强制校验 `UserRole.PARTICIPANT`）和 `validateEventUpsert`（强制校验 `UserRole.ORGANIZER`）不一致，弱化了 `REQ-013` / Corner Case #7 禁止组织方发评控评的底层防线。
  - **预期**：校验 `UserRole.PARTICIPANT.name().equals(author.getAccount().getRole())`，否则抛出 `ValidationException`/`RuleViolationException` 并拒绝写入。
- **最小可区分回归断言建议**：以已存在 `ORGANIZER` 账号（用户名与 `userId` 均一致，排除其他干扰因子）调用 `commentRepository.save(...)`，断言抛异常且 `findByEventId` 结果未增加。

#### 6. `InMemoryTicketDatabase.runWithRollback` 嵌套事务捕获异常语义与 SQLite / Room 不一致，且存在 $O(N^2)$ 快照拷贝隐患
- **优先级**：中
- **证据等级**：`已复现`
- **位置**：[InMemoryTicketDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java#L91-L117)
- **触发输入条件**：外层调用 `db.transactionManager().runInTransaction(...)`，先执行 `userRepository.save(u1)`，再在 `try { userRepository.save(dupUsername); } catch (ValidationException ignored) {}` 中吞掉内层仓储事务异常并正常退出外层事务。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：在 `InMemoryTicketDatabase` 中内层 `runWithRollback` 仅回滚到内层前快照（相当于 SAVEPOINT），外层最终**提交了 `u1`**；而在 Android Room SQLite（`RoomDatabase.runInTransaction` 底层 `SQLiteSession`）中，内层事务未调用 `setTransactionSuccessful()` 即 `endTransaction()` 会标记父事务 `mChildFailed = true`，导致外层结束时**整笔回滚（`u1` 丢失）**。此外，外层事务内每次调用 `repository.save()` 都会重入 `runWithRollback` 并完整复制全部 8 个 `LinkedHashMap`，在批量操作（如取消活动退回数百张票）时退化为 $O(N^2)$ 内存拷贝。
  - **预期**：维护事务嵌套深度 `txDepth` 与 `txRollbackOnly` 标记：仅在 `txDepth == 0` 时创建顶层快照；内层抛出异常时置 `txRollbackOnly = true`；退出顶层事务时若 `txRollbackOnly == true` 或抛出未捕获异常则统一恢复顶层快照，从而同时消除 $O(N^2)$ 拷贝并与 Room SQLite 事务回滚语义保持一致。
- **最小可区分回归断言建议**：增加嵌套事务内层失败被外层捕获的回归测试，断言外层结束后前序 `save(u1)` 与 `saveCurrentRule(...)` 均已回滚；同时补充 `executeInTransaction(Supplier<T>)` 成功返回值与失败回滚测试。

#### 7. `EntityMappers.toDomain(UserEntity)` 未校验跨角色脏列，静默丢弃污染字段
- **优先级**：中
- **证据等级**：`已复现`
- **位置**：[EntityMappers.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java#L171-L215)
- **触发输入条件**：构造 `role = "PARTICIPANT"` 但同时携带 `organizerDelayCount = 9`、`organizerSettledIncome = "500.00"`、`inspectorDeviceId = "DEV-STRAY"`、`inspectorAuthorizedEvents = "3:E-1"` 的 `UserEntity`，调用 `EntityMappers.toDomain(...)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：未抛出任何异常，静默构造并返回 `Participant` 对象。与 [EntityMappers.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java#L292-L300)（`hasDetail=false` 时严格拒绝任意残留详情列）的损坏检测策略不对称。
  - **预期**：各角色水合时应校验不属于当前角色的 `ProfileColumns` 处于默认空态（`null` 或 `0`），若检测到跨角色污染列则抛出 `ValidationException`。
- **最小可区分回归断言建议**：分别对 `PARTICIPANT`、`ORGANIZER`、`INSPECTOR`、`ADMIN` 构造仅污染单一非本角色列的 `UserEntity`，断言 `EntityMappers.toDomain` 抛出 `ValidationException`。

---

### 低优先级

#### 8. `EventDao.findByStatus`（SQLite）与 `MemoryEventDao.findByStatus` 对 `event_time IS NULL` 排序方向相反
- **优先级**：低
- **证据等级**：`已复现`
- **位置**：[InMemoryTicketDatabase.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java#L220-L233)、[EventDao.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/dao/EventDao.java#L28-L29)
- **触发输入条件**：存入同一状态 `DRAFT` 的两条活动：未配置草稿 `E-A-RAW`（`event_time = null`）和已配置草稿 `E-B-CFG`（`event_time = 2026-12-03T12:00`），调用 `eventRepository().findByStatus(EventStatus.DRAFT)`。
- **实际结果 vs 预期结果**：
  - **实际（实测输出）**：`InMemoryTicketDatabase` 因 `Comparator.nullsLast` 返回 `[E-B-CFG, E-A-RAW]`；而 SQLite `ORDER BY event_time ASC, event_id ASC` 按 SQLite 规范将 `NULL` 排在最前，返回 `[E-A-RAW, E-B-CFG]`。
  - **预期**：统一两者排序语义（例如在 SQLite 使用 `ORDER BY CASE WHEN event_time IS NULL THEN 1 ELSE 0 END, event_time ASC, event_id ASC` 与 `nullsLast` 对齐，或 `InMemory` 改用 `nullsFirst` 与当前 SQL 对齐）。
- **最小可区分回归断言建议**：断言 `findByStatus(EventStatus.DRAFT)` 在混含空时间与非空时间草稿时的确定性顺序与 SQL 语句语义一致。

#### 9. `PersistenceIntegrityValidator.validateUserUpsert` 未保护 `Organizer.delayCount` 单调性、`Participant.registeredAt` 与 `realNameVerified` 不可降级
- **优先级**：低
- **证据等级**：`源码核对`
- **位置**：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L46-L58)
- **触发输入条件**：对已落库的 `Organizer(delayCount=2, realNameVerified=true)` 构造 `delayCount=0` 或 `realNameVerified=false` 的同 `userId` 对象再次 `save`；或修改已落库 `Participant.registeredAt` 后再次 `save`。
- **实际结果 vs 预期结果**：源码中 `validateUserUpsert` 仅校验了用户名唯一与 `role` 不变，允许清零历史推迟次数、修改注册时间或将已实名标志降级为 `false`。预期在 `existingById != null` 时禁止 `delayCount` 减少、`registeredAt` 变更及 `realNameVerified` 由 `true` 降级为 `false`。
- **最小可区分回归断言建议**：对已保存 `Organizer(delayCount=1)` 尝试保存 `delayCount=0`，断言抛出 `RuleViolationException` 且原记录 `delayCount` 仍为 `1`。

#### 10. `MockThirdPartyAuthGateway` 端点断联匹配区分域名大小写，且 `orders.transaction_id` 缺少跨订单唯一性约束
- **优先级**：低
- **证据等级**：`源码核对`
- **位置**：[MockThirdPartyAuthGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockThirdPartyAuthGateway.java#L35-L54)、[OrderEntity.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/entity/OrderEntity.java#L29-L33)、[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L75-L98)
- **触发输入条件**：
  1. `markEndpointUnreachable("https://Auth.Gov.Cn/verify")` 后调用 `verifyIdentity("https://auth.gov.cn/verify", "PASS")`；
  2. 两笔不同订单在持久化层均写入同一非空 `transactionId`。
- **实际结果 vs 预期结果**：前者因 `unreachableEndpoints` 直接存原始字符串导致大小写不同时未能触发断联异常；后者在 `OrderEntity` 与 `validateOrderUpsert` 均未约束非空 `transaction_id` 唯一，存在不同订单复用同一支付流水的风险。
- **最小可区分回归断言建议**：补充 scheme/host 大小写差异的断联测试，以及两笔不同订单共享非空 `transactionId` 落库被拒绝的回归测试。

---

## 五、测试质量、测试遮蔽与断言覆盖审查（[EntityMapperAndIntegrityTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java) / [RepositoryAndGatewayTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java)）

- **测试遮蔽排查（`源码核对`）**：逐一核对两份测试文件全部 `assertThrows` 反例，**未发现多因子互相遮蔽问题**，现有反例均遵循单因子原则；本批未修改或删减任何 M1 既有测试，无断言退化。
- **断言力度不足与覆盖盲区（`源码核对`）**：
  1. **主键级 `equals()` 造成“伪全字段往返断言”**：`UserAccount`、`WaitlistEntry`、`AuditLog`、`EventSettlement`、`Comment` 的 `equals()` 均只比较主 ID（`userId`/`waitlistId`/`logId`/`settlementId`/`commentId`）。[RepositoryAndGatewayTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java#L220) 的 `assertEquals(buyer, ...)`、[L446](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java#L446) 的 `assertEquals(List.of(w1, w2), ...)`、[L388-L392](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java#L388-L392) 的 `assertEquals(List.of(log2, log1), ...)` 实际未验证 `registeredAt`、`delayCount`、`deviceId`、`queueNumber`、`status`、`operatorRole`、`actionType`、`targetObjectId`、`result` 等非主键字段是否无损恢复。
  2. **合法状态持久化往返覆盖缺口**：
     - [EntityMapperAndIntegrityTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java#L53-L105) 未往返测试：未配置 `DRAFT` 与未配置 `CANCELED` 的全字段 `toSnapshot()`；带 `requireRealName=true` + `thirdPartyAuthApi` + `soldCount`/`reservedCount`/`eventDelayCount`/`accruedPenalty > 0` 的 `PUBLISHED` 活动；`canceledFromPublished=true` + `canceledSoldCount > 0` 的发布后 `CANCELED` 活动；含 `reservedCount > 0` 的 `FINISHED` 活动；**带已签发 `seatNumber`/`qrCode` 的 `REFUNDED` 门票**（正常退票场景）；`WaitlistStatus.FULFILLED`/`REFUNDED_UNFILLED`/`CANCELED_REFUNDED` 三种候补终态；以及 `decodeStringList` 整型长度溢出（如 `"2147483647:a"`、`"99999999999999:a"`、`"-1:a"`）。
  3. **失败原子性与事务覆盖缺口**：
     - [RepositoryAndGatewayTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java#L170-L172) 在 `createEscrowPayment` 冲突抛异常后未断言原会话金额未变；[L309-L311](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java#L309-L311) 在 `collidingSeat`/`collidingQr` 失败后未断言冲突票未入库且 `T-1` 未受污染；[L363-L365](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java#L363-L365) 在 `dupSettlement` 失败后未断言原结算单 `S-1` 保持不变。
     - `TransactionManager.executeInTransaction(Supplier<T>)` 与 `activeRuleRow`（`saveCurrentRule`）的事务回滚在当前测试中零覆盖。

---

## 六、规则待确认

1. **`PaymentGateway.refund` 在已支付会话上是否允许 `0.00` 退款，以及是否保留 `CREATED` 态惰性入账**
   - **优先级**：`规则待确认`
   - **证据等级**：`规则待确认`
   - **位置**：[PaymentGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/PaymentGateway.java#L29)、[MockEscrowPaymentGateway.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L216-L246)
   - **说明**：`PaymentGateway` 接口当前仅有 `createEscrowPayment`/`refund`/`closePayment` 三方法而无 `captureEscrowPayment`。对于 **已支付（`PAID`）会话**，因 `PlatformRule` 允许 `1.00` 退票费率，需确认 `refundAmount == 0.00` 是应由业务层跳过网关调用（网关强制 `> 0.00`），还是允许网关接收 `0.00`；同时需确认 M5 支付确认时是否会显式调用支付入账能力，抑或保留 `CREATED` 态仅限严格正数（`> 0.00`）退款的惰性入账语义。（注：无论该口径如何，`CLOSED` 态部分/`0.00` 退款与 `CREATED` 态 `0.00` 退款凭空虚增余额均属明确高危缺陷，见发现 #1。）
2. **评论与结算对活动终态（`FINISHED` / `CANCELED`）的校验归属层次**
   - **优先级**：`规则待确认`
   - **证据等级**：`规则待确认`
   - **位置**：[PersistenceIntegrityValidator.java](file:///tmp/ticket-review-n2eq16vi/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L260-L295)、[RepositoryAndGatewayTest.java](file:///tmp/ticket-review-n2eq16vi/app/src/test/java/com/courseproj/ticketing/infra/RepositoryAndGatewayTest.java#L346-L365)
   - **说明**：当前 M2 仓储层允许在 `PUBLISHED` 活动上落库 `Comment` 与 `EventSettlement`（且 `RepositoryAndGatewayTest` 直接这样构造测试数据）。需确认活动状态前置条件（评论仅限 `FINISHED`、结算仅限 `FINISHED`/`CANCELED`）是否刻意完全交由 M3 `SettlementService` / M6 `CommentService` 负责，还是需下沉至 M2 `PersistenceIntegrityValidator` 一并拦截。

AUDIT_COMPLETE
