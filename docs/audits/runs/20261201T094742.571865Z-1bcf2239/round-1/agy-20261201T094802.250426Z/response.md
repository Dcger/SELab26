# 第一轮残余缺陷审计报告（基线 `d7578dfc2fdb31c26e8a19af6c8722d5e14d40ac`）

> 审计角色：本轮只读审计者（第 1/2 轮），严格依据 [`AGENTS.md`](file:///tmp/ticket-review-56k830o9/AGENTS.md) 与 [`.agents/skills/audit-ticketing-module/SKILL.md`](file:///tmp/ticket-review-56k830o9/.agents/skills/audit-ticketing-module/SKILL.md) 执行审计六步法。

---

## 一、提交基线、门禁实测与变更精简性核查（Step 1）

- **审计基线与快照状态**：
  - 声明基线提交：`d7578dfc2fdb31c26e8a19af6c8722d5e14d40ac`（本审计工作区 `/tmp/ticket-review-56k830o9` 为无 `.git` 的临时快照副本，变更依据 [`evidence/changes.patch`](file:///tmp/ticket-review-56k830o9/evidence/changes.patch)，共 21 个文件、1,995 行 diff）。
- **门禁实测结果**：
  - 执行 `./gradlew checkstyle testDebugUnitTest lintDebug countLoc --offline`：**全部通过（33 tasks executed）**。
  - `checkstyle`：0 错误、0 警告；单文件最大行数 `Event.java` 587 行、`EntityMappers.java` 564 行，全部满足 `<= 600` 行上限。
  - `testDebugUnitTest`：16 个测试类、**87 个用例**全部通过（0 失败、0 错误、0 跳过）。
  - `lintDebug`：0 错误、1 条 Manifest 警告（`DataExtractionRules`）。
  - `countLoc`：`app/src/main/java` 共 96 个文件、10,426 有效代码行（满足 `> 1500` 红线）；`app/src/test/java` 共 17 个文件、5,325 有效代码行。
- **分层依赖与工程红线核查**：
  - `model/`、`dto/`、`exception/`、`repository/`、`gateway/`、`service/` **零 `import android.*`**；全仓零 `TODO`/`FIXME`、`@SuppressWarnings`、`@SuppressLint`、`CHECKSTYLE:OFF`；`ui/` 层零 `.database()` 与零 `repository` 包直接调用；核心金额运算全量走 `Money`（`BigDecimal`）。
  - 代码精简性：本次补丁未引入冗余包装类，删除了 `AdminConsoleActivity` / `OrganizerViewRenderer` 中过时的单场“推进至次日”与手动清扫入口，整体紧凑。
- **独立复现说明**：下文所有标注 **`已复现`** 的条目，均在仓库外临时目录编译独立 Java 复现程序并链接 `app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes` 与 `android-35/android.jar` 实际执行观测到输出（运行后已清理临时目录）。

---

## 二、历史报告与本轮 8 项目标改动逐条复验（Step 2）

### 2.1 对 [`docs/audits/M1.md`](file:///tmp/ticket-review-56k830o9/docs/audits/M1.md) 与 [`docs/audits/M4-M7.md`](file:///tmp/ticket-review-56k830o9/docs/audits/M4-M7.md) 的复验结论
- `M1.md`（历史高/中优先级项）与 `M4-M7.md`（R2-1 ~ R2-12）均已完成主干收敛：`Theme.MaterialComponents.Light.NoActionBar` + `MODE_NIGHT_NO`、Edge-to-Edge `WindowInsetsCompat`、UI 分层隔离、`MockEscrowPaymentGateway` 留存手续费水合、`CornerCaseSimulationTest` 16 场景拆分均已落地，无历史回退。

### 2.2 对 `evidence/changes.patch` 8 项人工审查修复目标的核验结论

| 序号 | 目标修复项 | 核验状态 | 残余问题定位 |
| :---: | :--- | :--- | :--- |
| 1 | 草稿创建/修改/提审时间校验与实名端点一致性 | **基本解决，1 处异常顺序偏差** | `EventService.auditEvent` 审批时间检查早于状态机校验（**发现 #2**）。 |
| 2 | 待审过期场次醒目预警与组织方撤回待审入口 | **已解决** | `AdminConsoleActivity` 与 `OrganizerViewRenderer` 均已补齐红色预警条与撤回按钮。 |
| 3 | 活动完整详情只读弹窗（图文/视频/座位/同意书/费率快照） | **已解决** | `UiForms.formatFullEventDetail` 在管理端与组织方卡片均已接入。 |
| 4 | 表单无损时间回显（防 `.toHours()` 截断）与防空值被默认值覆盖 | **主干解决，2 处解析边界残余** | `UiForms.parseOptionalDateTime` 仅日期截止截断至 `23:59:59` 丢失最后 1 秒纳秒级记录，且未剥离全角空格 `U+3000`（**发现 #3**）。 |
| 5 | 全应用输入框/下拉框持久可见字段标签（`UiForms.addField`） | **已解决** | `MainActivity`、`ClientDashboardActivity`、`OrganizerViewRenderer`、`ScannerTerminalActivity`、`AdminConsoleActivity` 已全部覆盖。 |
| 6 | 业务时钟推进自动触发全量到期清理 | **主干解决，存在双次执行与无谓加锁** | `stepClock` 后 `addClockBanner` 紧接着二次执行 `syncDueDeadlines()`，且每次页面刷新遍历全部历史 `FINISHED` 场次加锁（**发现 #6**）。 |
| 7 | 退票手续费/实退金额持久化、不可篡改守卫与参与者明细展示 | **主干解决，存在跨表顺序漏洞与测试遮蔽** | 先存 `Ticket(REFUNDED)` 再存 `Order(REFUNDED)` 可落库不等退款额；回归测试遮蔽了 `verifyTicketUpdateMonotonicity`（**发现 #1**、**#7**）。 |
| 8 | 退票、候补退费、取消退款审计日志明示金额明细 | **部分遗漏** | `WaitlistService.closeOrRefundPendingOnCancel` 零审计日志，`TicketOrderService.refundLatePayment` 缺金额明细（**发现 #4**）。 |

---

## 三、公开入口穷举、失败原子性与持久化往返核查（Step 3 & Step 4）

已核对全部核心实体与服务的公开入口：
- **`Ticket`**（[`Ticket.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/model/Ticket.java)）：`createWaitlisting`、`issueForPaidOrder`、`rehydrate`、`toPersistedState`、`fulfillFromWaitlist`、`assignSeatAndQrCode`、`canTransitTo`、`transitState`、`recordRefund`。
  - 核对结果：`recordRefund` 先完成状态（仅限 `UNUSED`）、非空与 `[0, paidAmount]` 校验再写入 `refundedAmount` 与 `status`，具备失败原子性；`resolvePersistedRefund` 阻断未出票退款携带部分退款额及非退款态携带非零退款额；6 种合法 `TicketStatus`（含 0 元退/部分退/全额退/候补退）经 `EntityMappers.toEntity` $\rightarrow$ `toDomain` 可无损往返。但持久层跨表一致性仅在 `DaoTicketRepository` 单向校验（见 **发现 #1**）。
- **`Order` / `Event` / `EventSnapshot` / `EventRevision` / `PlatformRule` / `EventSettlement` / `AuditLog` / `Comment` / `WaitlistEntry`**：
  - 全部构造器、静态工厂、`rehydrate` 与状态流转入口未发现新的不变式绕过或裸 JDK 异常泄漏；`TicketingRoomDatabase` 已升级至 `version = 3` 并配合 `fallbackToDestructiveMigration()` 与 `TicketEntity.refundedAmount` 列匹配。
- **7 大 Service 公开入口**：
  - `AuthService`、`SettlementService`、`CheckInService`、`CommentService`、`EventService`、`WaitlistService`、`TicketOrderService` 全部公开方法已逐一复查，发现 `EventService.auditEvent` 异常顺序偏差（**发现 #2**）、`WaitlistService.closeOrRefundPendingOnCancel` 审计缺失（**发现 #4**）及 `EventService.assignInspectorByUsername` 鉴权顺序瑕疵（**发现 #5**）。

---

## 四、审计发现明细（Step 5 & Step 6）

### 发现 #1：`DaoOrderRepository` 未与已退款 `Ticket` 交叉校验退款额（跨表写入漏洞），且回归测试存在测试遮蔽导致 `Ticket.refundedAmount` 不可变守卫从未执行

- **优先级**：**中**
- **精确位置**：
  - [`PersistenceMutationGuards.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L108-L127) & [`L163-L167`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L163-L167)
  - [`DaoCoreRepositories.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/infra/db/DaoCoreRepositories.java#L205-L246) & [`L350-L372`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/infra/db/DaoCoreRepositories.java#L350-L372)
  - [`M4ToM7RoundTwoAuditRegressionTest.java`](file:///tmp/ticket-review-56k830o9/app/src/test/java/com/courseproj/ticketing/service/M4ToM7RoundTwoAuditRegressionTest.java#L93-L115)
- **证据等级**：**`已复现`**
- **触发输入条件**：
  1. **测试遮蔽路径**：在 `Order` 已为 `REFUNDED(95.00)` 且 `Ticket` 已为 `REFUNDED(95.00)` 的状态下，按 `M4ToM7RoundTwoAuditRegressionTest:93-108` 保存 `forgedRefund(REFUNDED, 80.00)`；
  2. **跨表不一致绕过路径**：在 `Order` 仍为 `PAID(100.00)` 时先保存 `Ticket(REFUNDED, 80.00)`，再保存 `Order(REFUNDED, 95.00)`。
- **实际结果 vs 预期结果**：
  - **实际结果（实测输出）**：
    ```text
    REPRO_1A_MASKING: RuleViolationException: Refunded ticket amount must match refunded order amount for f36e5c0a-de85-4d96-8578-98255e690b6d
    REPRO_1B_MISMATCH: persistedOrderRefund=95.00 persistedTicketRefund=80.00
    ```
    1. `DaoTicketRepository.save` 先调 `verifyTicketReferences`（命中 `verifyTicketOrderEligibility` L119-121），后调 `validateTicketUniqueness`（`verifyTicketUpdateMonotonicity` L163-167），导致本轮新增的“已持久化 `Ticket.refundedAmount` 不可篡改”守卫被完全遮蔽，在全仓单测中从未执行；
    2. `DaoOrderRepository` 未持有 `TicketDao` 做反向校验，反向写入顺序直接落库 `Order.refundedAmount=95.00` 与 `Ticket.refundedAmount=80.00` 矛盾账目。
  - **预期结果**：
    1. 在 `DaoOrderRepository.save` 中当 `candidate.status == REFUNDED` 且存在同 `orderId` 且已处于退款终态（`REFUNDED`/`WAITLIST_REFUNDED`）的 `TicketEntity` 时，对称校验两者退款额一致，不一致则抛 `RuleViolationException`；
    2. 单因子拆测两个守卫并校验异常语义：在 `Order` 仍为 `PAID` 时保存 `Ticket(REFUNDED, 95.00)` 后再保存 `Ticket(REFUNDED, 80.00)` 独立触发 `verifyTicketUpdateMonotonicity`；单独验证反向顺序写入不等退款额被 `OrderRepository.save` 拦截且 `Order` 保持 `PAID`。
- **最小可区分回归断言建议**：
  - 独立测试 1：`Order(PAID)` 下保存 `Ticket(REFUNDED, 95.00)`，再保存 `Ticket(REFUNDED, 80.00)`，断言抛 `RuleViolationException` 且消息含 `"Persisted refundedAmount cannot be altered"`、库中仍为 `95.00`；
  - 独立测试 2：`Order(PAID)` 下已存 `Ticket(REFUNDED, 80.00)`，再保存 `Order(REFUNDED, 95.00)`，断言抛 `RuleViolationException` 且库中 `Order` 仍为 `PAID`。

---

### 发现 #2：`EventService.auditEvent` 审批时间守卫早于状态机校验，对非 `PENDING_REVIEW` 活动抛出错误异常类型

- **优先级**：**中**
- **精确位置**：[`EventService.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/service/EventService.java#L94-L106)
- **证据等级**：**`已复现`**
- **触发输入条件**：
  1. 对 `eventTime` 已过去的 `PUBLISHED` 活动调用 `auditEvent(adminId, eventId, true)`；
  2. 对未配置 `eventTime == null` 的 `DRAFT` 活动调用 `auditEvent(adminId, eventId, true)`。
- **实际结果 vs 预期结果**：
  - **实际结果（实测输出）**：
    ```text
    REPRO_2_AUDIT_ON_PUBLISHED_PAST: RuleViolationException: Cannot approve and publish an event whose eventTime has already passed
    REPRO_2_AUDIT_ON_UNCONFIGURED_DRAFT: RuleViolationException: Cannot approve and publish an event whose eventTime has already passed
    ```
    与本轮 `updateDraft`（L68-69）及 `submitForAudit`（L82-83）先校验状态机再校验未来时间的口径不一致。
  - **预期结果**：先校验 `event.transitStatus(approved ? EventStatus.PUBLISHED : EventStatus.REJECTED)`（事务内 `event` 为独立水合对象，抛出异常前未 `save`，不会污染持久化状态），再对 `approved == true` 检查 `!event.getEventTime().isAfter(now)`，确保非 `PENDING_REVIEW` 状态稳定抛出 `InvalidStateTransitionException`。
- **最小可区分回归断言建议**：对未配置 `DRAFT` 及过期 `PUBLISHED` 活动单因子调用 `auditEvent(adminId, id, true)`，断言抛出 `InvalidStateTransitionException` 且持久化状态未变。

---

### 发现 #3：`UiForms.parseOptionalDateTime` 仅日期上界截断至 `23:59:59` 漏筛当日最后 1 秒纳秒级记录，且日期解析未兼容 Unicode 空白（`U+3000`）

- **优先级**：**中**
- **精确位置**：[`UiForms.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/ui/common/UiForms.java#L213-L254)（重点 `L214`, `L241`, `L248`）
- **证据等级**：**`已复现`**
- **触发输入条件**：
  1. 存在开演时间由 `AppContainer.computeSameDayShowTime(2026-11-29T23:59:59.500)` 生成的 `2026-11-29T23:59:59.999999999` 活动，或时间戳为 `2026-11-29T23:59:59.500` 的审计日志；用户在搜索/审计截止日期输入 `"2026-11-29"`；
  2. 在选填起始/截止时间框输入全角空格 `"\u3000"`。
- **实际结果 vs 预期结果**：
  - **实际结果（实测输出）**：
    ```text
    REPRO_3A_DATE_ONLY_END: show=2026-11-29T23:59:59.999999999 toBound=2026-11-29T23:59:59 showAfterToBound=true lateLogMatched=false
    REPRO_3B_UNICODE_BLANK: ValidationException: 起始时间 格式错误（请填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd HH:mm:ss）: 　
    ```
    1. `L248` 返回 `d.atTime(23, 59, 59)`（纳秒为 `0`），导致当日 `23:59:59.000000001` ~ `23:59:59.999999999` 的活动与审计日志被漏筛；
    2. `L214` / `L241` 使用 `.trim()` 而非 `DomainPreconditions.optionalTrimmed(...)`，全角空格被当成非法格式拒绝。
  - **预期结果**：`L248` 改为 `d.atTime(LocalTime.MAX)`；`L214` / `L241` 改用 `DomainPreconditions.optionalTrimmed(rawInput)`（3 行精简修改）。
- **最小可区分回归断言建议**：断言 `UiForms.parseOptionalDateTime("2026-11-29", "截止时间", true)` 返回 `LocalDate.of(2026, 11, 29).atTime(LocalTime.MAX)` 且 `AuditLogFilter.matches` 命中 `23:59:59.500` 日志；断言 `parseOptionalDateTime("\u3000", "起始时间", false)` 返回 `null`。

---

### 发现 #4：活动取消处理 `PENDING` 订单（含银行已扣款对账退款）时零审计日志，且延迟回调自动退款审计缺金额明细

- **优先级**：**中**
- **精确位置**：
  - [`WaitlistService.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/service/WaitlistService.java#L197-L226)
  - [`TicketOrderService.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/service/TicketOrderService.java#L118-L135) & [`L170-L185`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/service/TicketOrderService.java#L170-L185)
- **证据等级**：**`已复现`**（`WaitlistService` 零日志）/ **`源码核对`**（`refundLatePayment` 缺金额明细）
- **触发输入条件**：`PUBLISHED` 活动存在 1 笔未支付 `PENDING` 订单与 1 笔银行已扣款但回调未到达的 `PENDING` 订单，组织方调用 `EventService.cancelEvent`。
- **实际结果 vs 预期结果**：
  - **实际结果（实测输出）**：
    ```text
    REPRO_4_CANCEL_PENDING_AUDIT: unpaidStatus=CLOSED capturedStatus=REFUNDED logsForUnpaid=0 logsForCaptured=0 totalNewLogs=1
    ```
    两笔订单分别完成关单与全额退款，但 `AuditLog` 中针对这两个 `orderId` 的记录数均为 `0`（而 `TicketOrderService.closePending` 同场景会追加 `ORDER_CLOSE` 与 `ORDER_PAYMENT`）。此外 `TicketOrderService.refundLatePayment` 仅记录 `"REFUNDED"`，未与本轮其他退款审计统一输出 `paid=..., fee=0.00, refunded=...`。
  - **预期结果**：`closeOrRefundPendingOnCancel` 接收 `now` 参数，未付款关单追加 `AuditAction.ORDER_CLOSE`，已扣款对账全退追加 `AuditAction.ORDER_PAYMENT`（结果包含 `paid=..., fee=0.00, refunded=...`）；`TicketOrderService` 延迟支付自动退款路径同步在 `ORDER_PAYMENT` 结果中明示金额明细。
- **最小可区分回归断言建议**：构造含未付 `PENDING` 与已扣款 `PENDING` 订单的 `PUBLISHED` 活动执行 `cancelEvent`，断言两条目标 `orderId` 均存在对应审计日志且已扣款单日志包含 `paid=...`、`fee=0.00`、`refunded=...`。

---

### 发现 #5：`EventService.assignInspectorByUsername` 在 RBAC 鉴权与事务外先查用户名，导致越权调用暴露用户名存在性差异

- **优先级**：**低**
- **精确位置**：[`EventService.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/service/EventService.java#L203-L212)
- **证据等级**：**`已复现`**
- **触发输入条件**：`PARTICIPANT` 账号调用 `assignInspectorByUsername(buyerId, eventId, "no_such_user")` 与 `assignInspectorByUsername(buyerId, eventId, "scanner")`。
- **实际结果 vs 预期结果**：
  - **实际结果（实测输出）**：
    ```text
    REPRO_5_AUTH_ORDER: nonExistent=[ValidationException: Inspector account not found: no_such_user] existing=[PermissionDeniedException: User USR-... lacks required role ORGANIZER]
    ```
    非组织方/未认证调用者可借异常类型差异探测用户名是否存在，且查用户名与后续授权跨两次独立加锁。
  - **预期结果**：将 `assignInspectorByUsername` 包入 `runInTransaction`，先执行 `organizer(organizerUserId)` 鉴权后再按用户名解析目标账号。
- **最小可区分回归断言建议**：参与者调用 `assignInspectorByUsername(buyerId, eventId, "no_such_user")` 断言抛出 `PermissionDeniedException`。

---

### 发现 #6：`UiKit.stepClock` 与 `addClockBanner` 导致单次推进时钟连续两遍全量清理，且每次界面刷新遍历历史 `FINISHED` 场次加写锁；搜索框非法时间条件会污染后续无关刷新

- **优先级**：**低**
- **精确位置**：
  - [`UiKit.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/ui/common/UiKit.java#L320-L351)
  - [`AppContainer.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/di/AppContainer.java#L296-L337)
  - [`ClientDashboardActivity.java`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/ui/client/ClientDashboardActivity.java#L106-L116) & [`L170-L182`](file:///tmp/ticket-review-56k830o9/app/src/main/java/com/courseproj/ticketing/ui/client/ClientDashboardActivity.java#L170-L182)
- **证据等级**：**`源码核对`**（已通过 `REPRO_6` 验证连续第二次同步恒为空转）
- **触发输入条件**：
  1. 任意页面点击时钟栏 `+16分/+1天/+3天/+7天`，或系统存在多个已完结 `FINISHED` 场次时触发任意页面刷新；
  2. 参与者搜索框输入非法日期如 `"2026-02-31"` 点击“按条件搜索 / 刷新”，随后不清空搜索框直接执行退票或点击时钟推进。
- **实际结果 vs 预期结果**：
  - **实际结果**：
    1. `stepClock` 先调用 `advanceClockAndSync(delta)` 触发 `onAdvanceListener` 跑完 `runAllDueDeadlineCleanups`，随即 `onChanged.run()` 进入 `addClockBanner` 再次同步调用 `c.syncDueDeadlines()`；且 `runAllDueDeadlineCleanups` L309-312 每次刷新都对所有历史 `FINISHED` 活动逐场进入 `refundUnfilledWaitlist`（`payments.lock -> db.lock`）和 `expireUncheckedTickets`（`db.lock`）；
    2. `ClientDashboardActivity` L110-115 先将非法字符串写入字段 `startFromText`/`startToText` 再 `refresh()`，导致后续所有无关 `refresh()` 反复弹出“筛选条件错误”提示框。
  - **预期结果**：
    1. `runAllDueDeadlineCleanups` 对 `alreadyFinished` 仅当 `findActiveQueueByEventOrdered` 非空时才调 `refundUnfilledWaitlist`，且可避免 `stepClock` 回调内二次重复同步；
    2. `ClientDashboardActivity` 点击搜索按钮时先预校验 `fromEt`/`toEt` 及 `new EventSearchCriteria(...)`，全部合法后再更新字段并 `refresh()`，校验失败仅弹窗不覆盖原有效条件。
- **最小可区分回归断言建议**：验证合法筛选后输入非法日期不会污染已生效的搜索状态；`AppContainer` 同步方法对已完全清理的 `FINISHED` 场次零额外写事务。

---

### 发现 #7（测试质量）：本轮新增 `Ticket.recordRefund`、`Ticket.rehydrate` 退款额非法分支及 `CANCELED_REFUND` / `WAITLIST_PROCESS` 金额审计缺少回归断言（Step 5）

- **优先级**：**低**
- **精确位置**：[`M4ToM7RoundTwoAuditRegressionTest.java`](file:///tmp/ticket-review-56k830o9/app/src/test/java/com/courseproj/ticketing/service/M4ToM7RoundTwoAuditRegressionTest.java#L60-L144) & [`L237-L303`](file:///tmp/ticket-review-56k830o9/app/src/test/java/com/courseproj/ticketing/service/M4ToM7RoundTwoAuditRegressionTest.java#L237-L303)
- **证据等级**：**`源码核对`**
- **核查明细**：
  - **无断言退化**：对比 `evidence/changes.patch`，原有测试覆盖（含 `r2_7` 过期提交/批准/驳回与 `r2_6` 自动到期同步）均被保留或增强。
  - **残余覆盖缺口**：
    1. `Ticket.recordRefund` 缺少失败原子性断言（传 `null`、`-0.01`、`paidAmount + 0.01`，以及对 `WAITLISTING`/`CHECKED_IN`/`REFUNDED` 票调用后断言 `status` 与 `refundedAmount` 均未变）；
    2. `Ticket.rehydrate` 缺少 `resolvePersistedRefund` 非法单因子反例（未出票 `REFUNDED` / `WAITLIST_REFUNDED` 携带部分退款额、`UNUSED` 携带非零退款额、`REFUNDED` 携带超额或负退款额）以及全部 6 种合法 `TicketStatus` 经 `EntityMappers` 往返验证；
    3. `r2_6` 未断言自动退费后的 `WAITLIST_PROCESS` 审计日志含 `paid=200.00, fee=0.00, refunded=200.00`，亦未断言活动取消对 `UNUSED` 票生成的 `CANCELED_REFUND` 审计明细。

---

## 五、规则待确认项汇总（延续保留，无新增）

以下 5 项已在 [`docs/audits/M1.md`](file:///tmp/ticket-review-56k830o9/docs/audits/M1.md) 与 [`docs/audits/M4-M7.md`](file:///tmp/ticket-review-56k830o9/docs/audits/M4-M7.md) 登记为 **`规则待确认`**，需求文档未定口径前继续保持克制，不强行固化为刚性业务断言：
1. 未发布活动（`DRAFT`/`PENDING_REVIEW`/`REJECTED`）取消/撤回是否计收违约赔偿金；
2. 极端微额票池（如 `0.01` 元、容量 `1`）按百分比舍入至 `0.00` 元时的赔偿递增下限规则；
3. 活动已开演但 0 人检票时是否允许组织方调用 `delayEvent` 推迟；
4. 同一有效持票参与者对同一已完结活动是否允许多条追评；
5. 已开演但未过检票日零点的 `PUBLISHED` 活动在 `searchEventsForParticipant` 中是否继续展示。

---

## 六、已核对范围清单

- **基线与补丁**：[`evidence/changes.patch`](file:///tmp/ticket-review-56k830o9/evidence/changes.patch)、[`AGENTS.md`](file:///tmp/ticket-review-56k830o9/AGENTS.md)、[`.agents/skills/audit-ticketing-module/SKILL.md`](file:///tmp/ticket-review-56k830o9/.agents/skills/audit-ticketing-module/SKILL.md)、[`docs/audits/M1.md`](file:///tmp/ticket-review-56k830o9/docs/audits/M1.md)、[`docs/audits/M4-M7.md`](file:///tmp/ticket-review-56k830o9/docs/audits/M4-M7.md)、[`docs/acceptance-plan.md`](file:///tmp/ticket-review-56k830o9/docs/acceptance-plan.md)。
- **M1 领域模型与 DTO**：`Event`、`EventSnapshot`、`EventRevision`、`EventDetail`、`Order`、`Ticket`、`Money`、`PlatformRule`、`EventSettlement`、`AuditLog`、`Comment`、`WaitlistEntry`、`Organizer`、`Inspector`、`DomainPreconditions`、`EventDraftCommand`、`EventSearchCriteria`、`AuditLogFilter`、`ParticipantEventView`、`OrganizerStatsDto`、`CheckInResultDto`。
- **M2 存储与网关**：`TicketingRoomDatabase`、`RoomTicketDatabase`、`InMemoryTicketDatabase`、`DaoCoreRepositories`、`DaoGovernanceRepositories`、`EntityMappers`、`PersistenceIntegrityValidator`、`PersistenceMutationGuards`、`MockEscrowPaymentGateway`、`MockThirdPartyAuthGateway`。
- **M3~M6 业务服务**：`AuthService`、`SettlementService`、`EventService`、`WaitlistService`、`TicketOrderService`、`CheckInService`、`CommentService`。
- **M7 装配与 UI**：`TicketingApplication`、`AppContainer`、`MutableAppClock`、`UiKit`、`UiForms`、`QrCodeRenderer`、`MainActivity`、`ClientDashboardActivity`、`OrganizerViewRenderer`、`ScannerTerminalActivity`、`AdminConsoleActivity`、`AndroidManifest.xml`、`themes.xml`。
- **测试集**：全量 16 个测试类（87 个 JUnit 用例实测通过），重点逐行核对 [`M4ToM7RoundTwoAuditRegressionTest.java`](file:///tmp/ticket-review-56k830o9/app/src/test/java/com/courseproj/ticketing/service/M4ToM7RoundTwoAuditRegressionTest.java) 与 [`CornerCaseSimulationTest.java`](file:///tmp/ticket-review-56k830o9/app/src/test/java/com/courseproj/ticketing/simulation/CornerCaseSimulationTest.java)。

AUDIT_COMPLETE
