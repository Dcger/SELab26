# 第 1/2 轮双 Agent（Gemini 4 Neon High + GPT-6.2 Astra High）审计发现逐项处置记录

## 一、GPT-6.2 Astra 独立优先发现处置

1. **【高】Room 数据库 v2 -> v3 升级缺少非破坏性 `Migration` 导致历史记录丢失**：
   - **处置**：已修复。在 `TicketingRoomDatabase` 中新增 `MIGRATION_1_2`（新增并回填 `orders.refunded_amount`）与 `MIGRATION_2_3`（新增可空列 `tickets.refunded_amount`，按关联 `orders.refunded_amount` 优先回填退款终态票以保留阶梯手续费，并创建 `runtime_state` 表），在 `createPersistent` 中注册 `.addMigrations(MIGRATION_1_2, MIGRATION_2_3)` 并移除 `.fallbackToDestructiveMigration()`。
   - **回归测试**：`EntityMapperAndIntegrityTest#nonDestructiveMigrationsCrossTableRefundSymmetryAndRateLockGuards` 校验源码移除破坏性回退、校验两条迁移 SQL 语句及原付 `100.00` / 实退 `95.00` 升级回填后票面仍保留 `5.00` 手续费且审计日志无损。

2. **【高】进程重启导致模拟业务时钟回拨（`Refund predates purchase`）**：
   - **处置**：已修复。通过 `TicketDatabase` 的 `runtime_state` 表（`RuntimeStateEntity` + `SettlementDao`）持久化 `clock_offset`，`AppContainer` 构造时在首次同步或业务调用前自动恢复时钟偏移，仅在 `resetDemoData()` 时随清库一并归零。
   - **回归测试**：`M4ToM7RoundTwoAuditRegressionTest#partialRefundRetainedFeeSurvivesRestartAndIdempotentReplay_r2_5` 推进 1 天购票后以**全新 `new MutableAppClock(ZoneOffset.UTC)`** 重建容器，断言重启时间不早于购票时间且退票成功。

3. **【高】进程重启丢失银行已扣款待回调的 `PENDING` 托管状态**：
   - **处置**：已修复。`MockEscrowPaymentGateway` 注册 `capturedPaymentObserver` 将已扣款流水号持久化至 `runtime_state`（`escrow_captured:<orderId>`），`AppContainer.rehydrateEscrowGateway()` 恢复时识别该状态将对应 `PENDING` 会话还原为 `EscrowSessionStatus.PAID` 并恢复托管余额。
   - **回归测试**：`RoundOneAuditRemediationTest#capturedPendingEscrowSurvivesRestartAndCancelAuditsAllOrders` 验证银行扣款后重启容器并执行取消活动，订单转为 `REFUNDED` 全额退款、无出票，迟到回调重放不再重复退款或追加日志。

4. **【中】购票确认弹窗知情同意书默认已勾选（偏离 `AC-19`）**：
   - **处置**：已修复。`ClientDashboardActivity.showPurchaseDialog` 中同意书复选框默认改为 `false`（`"我已阅读并同意以上条款（须主动勾选方可下单）"`）。
   - **回归测试**：`RoundOneAuditRemediationTest#adminDetailAuditExceptionPriorityRbacAndUiFormEdgeCases` 验证 UI 源码默认未勾选，且在有余票与售罄两类场景下未勾选提交均抛 `ValidationException`、零建单零预占。

5. **【中】管理员显式查看活动完整详情未记录 `ADMIN_QUERY_SENSITIVE` 审计日志（`REQ-016`）**：
   - **处置**：已修复。在 `EventService` 新增 `queryEventDetailForAdmin(adminUserId, eventId, now)` 统一执行管理员鉴权并追加 `ADMIN_QUERY_SENSITIVE` 日志；`AdminConsoleActivity` 待审与各状态活动卡片的“查看活动完整详情（自动留痕）”均接入该入口，普通列表刷新不重复记日志。
   - **回归测试**：`RoundOneAuditRemediationTest#adminDetailAuditExceptionPriorityRbacAndUiFormEdgeCases`。

## 二、Gemini 4 Neon 7 项发现及 Astra 复核补充处置

1. **【中】`DaoOrderRepository` 缺少反向跨表退款额一致性校验 + 回归测试遮蔽 `verifyTicketUpdateMonotonicity`**：
   - **处置**：已修复。`DaoOrderRepository` 注入 `TicketDao`，在 `PersistenceIntegrityValidator.verifyRefundedOrderMatchesTicket` 中对称校验已退款票与退款订单金额一致；拆分单因子测试消除遮蔽。
   - **回归测试**：`EntityMapperAndIntegrityTest#nonDestructiveMigrationsCrossTableRefundSymmetryAndRateLockGuards` 分别在 `Order(PAID)` 下单因子验证已退款票改写金额命中 `"Persisted refundedAmount cannot be altered"`（原票仍为 `95.00`），以及反向保存不等额退款订单失败且原订单保持 `PAID`。

2. **【低】`EventService.auditEvent` 审批时间检查早于状态机校验**：
   - **处置**：已修复。先调用 `event.transitStatus(...)` 校验 `PENDING_REVIEW` 前置状态（非待审统一抛 `InvalidStateTransitionException`），再对 `approved == true` 检查开演时间是否已过。
   - **回归测试**：`RoundOneAuditRemediationTest#adminDetailAuditExceptionPriorityRbacAndUiFormEdgeCases`。

3. **【中】`UiForms.parseOptionalDateTime` 仅日期截止截断至 `23:59:59` 且未剥离 Unicode 全角空白 `U+3000`**：
   - **处置**：已修复。截止日期改用 `d.atTime(LocalTime.MAX)`（`23:59:59.999999999`），输入统一走 `DomainPreconditions.optionalTrimmed`。
   - **回归测试**：`RoundOneAuditRemediationTest#adminDetailAuditExceptionPriorityRbacAndUiFormEdgeCases` 验证 `.999999999` 命中、次日零点不命中、`" \u3000 "` 返回 `null`。

4. **【中】活动取消处理 `PENDING` 订单缺审计日志、延迟回调自动退款缺金额明细、取消逐票退款操作人归属偏差**：
   - **处置**：已修复。提取共享 `WaitlistService.formatRefundAudit`，`refundCanceledEvent` 传入实际操作者 `Organizer` 账号与角色，为取消关单追加 `ORDER_CLOSE`、为已扣款待回调单追加 `ORDER_CLOSE` + `ORDER_PAYMENT`（含 `paid/fee/refunded`）；`TicketOrderService` 迟到回调退款统一输出 `paid/fee/refunded`。
   - **回归测试**：`RoundOneAuditRemediationTest#capturedPendingEscrowSurvivesRestartAndCancelAuditsAllOrders` 与 `naturalOrderExpiryLateCallbackAuditMidSeedHealAndClockBounds`。

5. **【低】`EventService.assignInspectorByUsername` 在鉴权前先查用户名**：
   - **处置**：已修复。将用户名解析包入 `runInTransaction` 并置于 `organizer(...)` 与 `ownedEvent(...)` 校验之后。
   - **回归测试**：`RoundOneAuditRemediationTest` 对存在与不存在的目标用户名均断言同一 `PermissionDeniedException`。

6. **【低】时钟栏单步推进连续执行两遍全局清理、静止 `FINISHED` 场次空转加锁、搜索框非法日期污染筛选状态**：
   - **处置**：已修复。`AppContainer` 增加 `syncDueDeadlinesOnRender()` 合并单步推进后的紧邻重绘同步，对静止 `FINISHED` 场次仅在存在活跃候补或未核销 `UNUSED` 票时才进入写事务；`ClientDashboardActivity` 提取 `buildValidatedCriteria` 先校验再提交筛选字段。
   - **回归测试**：`RoundOneAuditRemediationTest` 用 `deadlineCleanupRunCount()` 断言单次推进加横幅重绘仅执行 1 次清理，并验证非法筛选日期抛异常阻断写入。

7. **【低】`Ticket.recordRefund` 失败原子性与 `Ticket.rehydrate` 脏退款字段回归补强**：
   - **处置**：已修复。在 `DomainModelTest#ticketRefundAtomicityAndCanceledSnapshotInvariants` 补齐 `null`、负数、超额、非 `UNUSED` 状态单因子断言及原字段保持断言；在 `EntityMapperAndIntegrityTest` 六态循环补齐 `refundedAmount` / `refundFee` 往返比较。

## 三、Astra 第三节公开入口与边界残余处置

1. **【中】`Ticket.assignSeatAndQrCode` 返回无法持久化恢复的半成品 `WAITLISTING` 对象**：
   - **处置**：已修复。`assignSeatAndQrCode` 原子完成凭证赋值与进入 `UNUSED`（与 `UML/class_diagram.puml` 保持一致），`transitState(UNUSED)` 显式拦截无凭证旁路。
   - **回归测试**：`DomainModelTest#ticketStatusExhaustiveMatrix`。

2. **【中】`DaoEventRepository.save` 对已有 `DRAFT/REJECTED` 活动直接保存待审快照可绕过当前费率锁定**：
   - **处置**：已修复。`DaoEventRepository` 注入 `SettlementDao`，在 `PersistenceIntegrityValidator.validateEventUpsert` 中对已有 `DRAFT/REJECTED -> PENDING_REVIEW` 跃迁强制核对三项快照与当前全局活跃规则一致。
   - **回归测试**：`EntityMapperAndIntegrityTest#nonDestructiveMigrationsCrossTableRefundSymmetryAndRateLockGuards` 单因子改动三项费率均断言阻断且原状态与快照不变。

3. **【中】已取消活动快照接受 `soldCount > canceledSoldCount` 不可达状态**：
   - **处置**：已修复。`EventSnapshot.validateActivity` 对 `publishedCancellation` 增加 `soldCount <= canceledSoldCount` 校验。
   - **回归测试**：`DomainModelTest#ticketRefundAtomicityAndCanceledSnapshotInvariants` 断言 `1/0` 被拒、`1/1` 与 `0/1` 可无损往返。

4. **【中】自然经过支付截止时间后未刷新页面仍被旧 `PENDING` 单阻断**：
   - **处置**：已修复。`TicketOrderService.submitOrder` 在事务内建单前自动清扫当前场次已自然过期的 `PENDING` 订单并重取库存。
   - **回归测试**：`RoundOneAuditRemediationTest#naturalOrderExpiryLateCallbackAuditMidSeedHealAndClockBounds`。

5. **【中】演示初始化在写入 5 个账号及首场草稿后中断的自愈断点**：
   - **处置**：已修复。`seedDemoDataIfEmpty` 整体包入托管与数据库原子事务，并以 `runtime_state` 中的 `demo_seed_complete=true` 作为完成判据，半途中断重试可完整自愈且二次调用幂等。
   - **回归测试**：`RoundOneAuditRemediationTest#naturalOrderExpiryLateCallbackAuditMidSeedHealAndClockBounds`。

6. **【低】`MutableAppClock.advance(Duration.ofSeconds(Long.MAX_VALUE))` 溢出污染时钟**：
   - **处置**：已修复。提交偏移前先验证 `Instant` 与 `LocalDateTime` 可表示性，溢出统一转为 `ValidationException`，不污染时钟且不触发清理监听器。
   - **回归测试**：`RoundOneAuditRemediationTest#naturalOrderExpiryLateCallbackAuditMidSeedHealAndClockBounds`。

7. **【低】含逗号图片 URL 编辑回显被拆分 & 草稿弹窗校验失败后自动关闭丢失输入**：
   - **处置**：已修复。新增 `UiForms.formatImageUrls` / `parseImageUrls` 按换行符分隔图片 URL（完整保留 URL 内部逗号）；`OrganizerViewRenderer.showDraftDialog` 改为仅在 `saveDraftFromDialog` 返回 `true` 时关闭弹窗，校验失败保留原输入。
   - **回归测试**：`RoundOneAuditRemediationTest#adminDetailAuditExceptionPriorityRbacAndUiFormEdgeCases`。

## 四、规则待确认项克制修正

- 已按 Astra 复核意见移除 `M4ToM7RoundTwoAuditRegressionTest` 中对待审撤回违约金写死 `Money.ZERO` 的策略断言，保留 `CANCELED` 状态与 `!isCanceledFromPublished()` 断言；其余 5 项历史 `规则待确认` 保持登记，待用户确认口径后再固化。
