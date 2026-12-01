# 第 2/2 轮 Coding Agent 独立替代复审报告（Astra 额度耗尽自审）

> 审计依据：严格遵循 [`AGENTS.md`](AGENTS.md) §5.3 与 [`.agents/skills/audit-ticketing-module/SKILL.md`](.agents/skills/audit-ticketing-module/SKILL.md) 审计六步法，结合 [`round-2/agy.md`](docs/audits/runs/20261201T094742.571865Z-1bcf2239/round-2/agy.md)、[`round-2/changes.patch`](docs/audits/runs/20261201T094742.571865Z-1bcf2239/round-2/changes.patch) 及上一轮 `round-1/*` 证据，逐条复核 Gemini 结论并独立排查全仓残余问题。

---

## 一、提交基线、门禁与代码精简性核查（Step 1）

- **提交基线与快照**：基线提交 `d7578dfc2fdb31c26e8a19af6c8722d5e14d40ac`，第 1 轮修复交接提交 `97b96b9`（对应 `round-2/changes.patch` 共 25 个文件）。
- **分层与精简指标核对**：
  - `model/`、`dto/`、`exception/`、`repository/`、`gateway/`、`service/` 纯 Java 核心零 `import android.*`；
  - 全仓零 `TODO`/`FIXME`、`@SuppressWarnings`、`@SuppressLint`、`CHECKSTYLE:OFF`；
  - 所有生产与测试文件均满足 Checkstyle 单文件 `<= 600` 行、单方法 `<= 80` 行、参数 `<= 8` 个、圈复杂度 `<= 15`。

---

## 二、对 `round-2/agy.md` 五项发现的逐条复核结论（Step 2）

| Gemini 发现 | 独立复核结论与证据等级 | 补充核查说明 |
| :--- | :--- | :--- |
| **发现 #1（高）** `MIGRATION_2_3` 未回填 `demo_seed_complete` 致升级首次启动触发 `clearAllTables()` 清库 | **确认 · `源码核对`（Gemini 已复现）** | 核对 `AppContainer.java:136-147, 205-212`：旧版完整库含 5 个演示账号但无 `demo_seed_complete` 键，`isDemoSeedComplete()` 返回 `false` 且 `hasAnyDemoUser()` 返回 `true`，冷启动必然误触发整库清空。须在迁移 SQL 与 `AppContainer` 双重识别“5 演示账号齐全且已有订单或已发布/完结/取消活动”的历史完整库并自动补齐 `demo_seed_complete=true`，同时保持“仅含 1 管理员或 5 账号 + 1 草稿且 0 订单”的半途中断继续自愈。 |
| **发现 #2（高）** 新增 `RuntimeStateEntity` 仍沿用 `version = 3` 且移除破坏性回退，旧 v3 升级启动崩溃 | **确认 · `源码核对`** | 核对 `TicketingRoomDatabase.java:47` 与编译产物 `TicketingRoomDatabase_Impl.java:100`：前序提交 `61faa55` 已是 `version = 3`（哈希 `a2c3ae294b8173f0f6d7fca8e7814750`，不含 `runtime_state`），第 1 轮修复后哈希变为 `dcfa33d7d7362f37d033b6e5a853e5f7`。须升至 `version = 4`，将建表与 `demo_seed_complete` 回填拆至 `MIGRATION_3_4`，注册 `MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4`。 |
| **发现 #3（中）** `MockEscrowPaymentGateway` 遗漏 `CLOSED` 迟到扣款水合、放行空白/重复 `txn`、`observer` 异常破坏原子性 | **确认 · `源码核对`（Gemini 已复现）** | 核对 `MockEscrowPaymentGateway.java:236-253, 422-460`：三处缺陷均属实。此外独立复审补充一处关联缺口（见下文 **独立发现 #S2**）。 |
| **发现 #4（低）** `MutableAppClock.advance` 无互斥锁调用 `offsetSaver`，存在并发乱序覆写与落库失败污染内存 | **确认 · `源码核对`** | 核对 `MutableAppClock.java:57-70`：`offset.updateAndGet` 与 `saver.accept` 分离，应以内部锁串行化“校验 + `saver.accept` + `offset.set`”，确保落库抛异常时内存偏移保持不变，释放锁后再触发 `onAdvanceListener`。 |
| **发现 #5（低）** 3 处单因子测试覆盖缺口 | **确认 · `源码核对`** | 确认需补齐：`r2_6` 自动候补退费日志 `SYSTEM` 操作人与金额明细断言、`REJECTED -> PENDING_REVIEW` 仓储费率锁单因子反例、`Ticket.rehydrate` 负数 `refundedAmount` 反例。 |

---

## 三、独立补充排查发现（Step 3 & Step 4）

在复核 `round-2/agy.md` 之外，逐行审查 `AppContainer`、`MutableAppClock`、`MockEscrowPaymentGateway` 及全部 UI / Service 公开入口，新增 2 项独立发现：

### 独立发现 #S1：`AppContainer.resetDemoData()` 在非删表清库回调下未重置持久化 `clock_offset`，且构造恢复未封装非法格式异常

- **优先级**：**中**
- **精确位置**：
  - [`AppContainer.java`](app/src/main/java/com/courseproj/ticketing/di/AppContainer.java#L101-L102)
  - [`AppContainer.java`](app/src/main/java/com/courseproj/ticketing/di/AppContainer.java#L308-L315)
- **证据等级**：**`源码核对`**
- **触发输入条件**：
  1. 容器传入 `NO_OP`（或未清除 `runtime_state` 的自定义清理回调），推进时钟 `+12h` 后调用 `resetDemoData()`，随后用同一数据库新建 `AppContainer`；
  2. `runtime_state` 中 `clock_offset` 存在损坏字符串（如 `"INVALID"`）时构造 `AppContainer`。
- **实际结果 vs 预期结果**：
  - **实际结果**：
    1. `resetDemoData()` 仅在内存调用 `clock.resetToSystemTime()` 而未将 `runtime_state["clock_offset"]` 覆写为 `"PT0S"`，导致下次重建 `AppContainer` 时旧的 `+12h` 偏移“死灰复燃”；
    2. `Duration.parse(raw)` 直接向调用方泄漏裸 JDK `DateTimeParseException`，违反 `SKILL.md` Step 4 禁止泄漏裸 JDK 异常的约定。
  - **预期结果**：
    1. `resetDemoData()` 显式持久化 `STATE_CLOCK_OFFSET = "PT0S"` 与清理瞬态标记 `skipNextRenderSync = false`；
    2. `AppContainer` 解析 `clock_offset` 时捕获 `DateTimeParseException` 并转化为 `ValidationException`。
- **最小可区分回归断言建议**：
  - 在 `clearStorageAction = NO_OP` 或重建容器场景下，推进时钟后调用 `resetDemoData()`，再用新时钟构造 `AppContainer`，断言 `restarted.clock().isSimulated()` 为 `false`；构造写入非法 `clock_offset` 的数据库，断言 `new AppContainer(...)` 抛出 `ValidationException`。

---

### 独立发现 #S2：`MockEscrowPaymentGateway.executeAtomically` 与 `clearAllSessions` 回滚/清空时未同步清理 `capturedPaymentObserver` 持久化的待回调记录

- **优先级**：**低**
- **精确位置**：[`MockEscrowPaymentGateway.java`](app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L142-L163) & [`L463-L472`](app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L463-L472)
- **证据等级**：**`源码核对`**
- **触发输入条件**：在未包裹外层数据库事务的场景下调用 `paymentGateway.executeAtomically(() -> { paymentGateway.captureEscrowPayment(orderId, "TXN-1"); throw new RuntimeException("abort"); })`，随后重建 `AppContainer`。
- **实际结果 vs 预期结果**：
  - **实际结果**：`executeAtomically` 将内存 `sessions` 回滚回 `CREATED` 且余额归零，但 `captureEscrowPayment` 期间通过 `capturedPaymentObserver` 写入 `runtime_state` 的 `"TXN-1"` 未被清除，重启水合后该订单又变成 `PAID`。
  - **预期结果**：在 `executeAtomically` 捕获异常回滚时，对本次原子块内新增变为 `PAID` 的 `orderId` 回调 `observer.accept(orderId, "")` 擦除持久化标记（若本身在外层 DB 事务内，DB 事务回滚与该擦除同样一致）。
- **最小可区分回归断言建议**：独立调用 `paymentGateway.executeAtomically` 扣款后抛异常回滚，再新建 `AppContainer` 重启水合，断言该 `PENDING` 订单网关状态仍为 `CREATED` 且 `capturedTransactionId` 为空。

---

## 四、全仓其余模块与前后端一致性核查清单（无新增问题）

已独立逐一复核以下范围，确认无其他残余逻辑或 UI 缺陷：
1. **前后端与多阶段校验一致性**：`EventDraftCommand`、`EventService.createDraft / updateDraft / submitForAudit / auditEvent`、`OrganizerViewRenderer.saveDraftFromDialog` 口径一致；
2. **表单回显与持久可见标签**：`UiForms.formatEditableDateTime / parseRequiredDateTime / parseOptionalDateTime / formatImageUrls / parseImageUrls / addField` 在登录注册、参与者、组织方、检票端、管理端全覆盖，无时间截断漂移与空值被默认值覆盖；
3. **自动时钟同步与到期批处理**：`MutableAppClock`、`AppContainer.runAllDueDeadlineCleanups / syncDueDeadlinesOnRender`、`UiKit.addClockBanner` 已闭环且削除“推进至次日”；
4. **退票金额与不可篡改审计明示**：`Ticket.refundedAmount / getRefundFee`、参与者退票弹窗与门票卡片、`TICKET_REFUND` / `WAITLIST_PROCESS` / `ORDER_PAYMENT` / `ADMIN_QUERY_SENSITIVE` 全链路明示且零实名隐私落库；
5. **5 项历史 `规则待确认`**：保持克制，未硬编码未定业务策略断言。

AUDIT_COMPLETE
