# 第 2/2 轮审计与独立复审（Gemini 4 Neon High + Coding Agent 自审）逐项处置记录

## 一、`round-2/agy.md` 五项发现处置

1. **【高】升级创建空 `runtime_state` 表未回填 `demo_seed_complete`，导致 v1/v2 升级首次冷启动 `seedDemoDataIfEmpty()` 误触发整库清空**：
   - **处置**：已修复。在 `TicketingRoomDatabase.MIGRATION_3_4` 中通过 SQL 对“5 个预置账号齐全且已存在订单或已发布/完结/取消活动”的完整历史库自动回填 `demo_seed_complete = 'true'`；同时在 `AppContainer.isDemoSeedComplete()` 中对满足相同条件但缺失该键的历史库自动补写完成标记并跳过清库，同时保留“仅含 1 管理员或 5 账号 + 1 草稿且 0 订单”的半途中断继续自愈。
   - **回归测试**：`RoundTwoAuditRemediationTest#legacyUpgradePreservesAllDataAndResetClearsPersistedClock`。

2. **【高】新增 `RuntimeStateEntity` 表仍沿用 `version = 3` 且移除破坏性回退，已安装旧 v3 APK 升级启动崩溃**：
   - **处置**：已修复。将 `TicketingRoomDatabase` 升级为 `version = 4`；`MIGRATION_2_3` 专注 `tickets.refunded_amount` 新增与关联订单回填；新增 `MIGRATION_3_4` 负责 `runtime_state` 建表与完成标记回填；`createPersistent` 注册 `.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)`。
   - **回归测试**：`EntityMapperAndIntegrityTest#nonDestructiveMigrationsCrossTableRefundSymmetryAndRateLockGuards` 校验 `version = 4`、三条迁移注册及 6 条 SQL 精确回放。

3. **【中】`MockEscrowPaymentGateway` 重启水合遗漏 `CLOSED` 迟到扣款、公开水合放行空白/重复 `txn`、`captureEscrowPayment` 监听器异常破坏失败原子性**：
   - **处置**：已修复。`rehydrateOrderSession` 支持 `PENDING` 与 `CLOSED` 两类未对账银行扣款，统一走 `optionalTrimmed` 与 `assertTransactionIdUnusedByOtherOrder`；`captureEscrowPayment` 先执行 `observer.accept` 再修改内存会话与余额。
   - **回归测试**：`RoundTwoAuditRemediationTest#closedOrderCaptureRehydrateGatewayGuardsAndClockSaverAtomicity` 单因子覆盖全部 3 条路径。

4. **【低】`MutableAppClock.advance` 无互斥锁调用 `offsetSaver` 导致并发乱序覆写与落库失败污染内存**：
   - **处置**：已修复。使用私有 `writeLock` 串行化偏移校验、`offsetSaver.accept` 与 `offset.set`（先落库后更新内存），释放锁后再触发 `onAdvanceListener`。
   - **回归测试**：`RoundTwoAuditRemediationTest` 注入写失败数据库，断言 `advance` 抛 `ValidationException` 后 `isSimulated()` 保持 `false` 且清理计数不变。

5. **【低】3 处单因子测试覆盖缺口补齐**：
   - **处置**：已全部补齐：
     1）`M4ToM7RoundTwoAuditRegressionTest#forwardClockDueCleanupsAndPendingOrdersOnFinishedEvents_r2_6` 断言自动候补退费 `WAITLIST_PROCESS` 日志操作人为 `SYSTEM` 且含 `paid=200.00, fee=0.00, refunded=200.00`；
     2）`EntityMapperAndIntegrityTest` 补充 `REJECTED -> PENDING_REVIEW` 费率锁拦截断言；
     3）`DomainModelTest#verifyTicketRefundRehydrateBounds` 补充负数 `refundedAmount`（`-0.01`）拦截断言。

## 二、`round-2/self-review.md` 两项独立补充发现处置

1. **【中】#S1 `AppContainer.resetDemoData()` 在非删表回调下未重置持久化 `clock_offset`，且构造解析未转化 `DateTimeParseException`**：
   - **处置**：已修复。`resetDemoData()` 显式写入 `clock_offset = PT0S` 与 `demo_seed_complete = false` 并重置瞬态同步标记；`restorePersistedClockOffset()` 捕获 `DateTimeParseException` 统一转化为 `ValidationException`。
   - **回归测试**：`RoundTwoAuditRemediationTest#legacyUpgradePreservesAllDataAndResetClearsPersistedClock`。

2. **【低】#S2 `MockEscrowPaymentGateway.executeAtomically` 回滚时未同步擦除 `capturedPaymentObserver` 已落库的流水标记**：
   - **处置**：已修复。`executeAtomically` 捕获异常回滚时通过 `rollbackCapturedObserver` 将本次原子块内新捕获的订单持久标记清空为 `""`（回滚异常通过 `addSuppressed` 保留，零吞异常）。
   - **回归测试**：`RoundTwoAuditRemediationTest#closedOrderCaptureRehydrateGatewayGuardsAndClockSaverAtomicity`。

## 三、规则待确认项汇总

- 5 项历史 `规则待确认` 继续保持登记，未硬编码未定策略断言。
