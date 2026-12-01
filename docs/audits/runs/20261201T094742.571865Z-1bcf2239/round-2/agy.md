# 第 2/2 轮只读审计报告（基线 `d7578dfc2fdb31c26e8a19af6c8722d5e14d40ac`）

> 审计角色：第 2/2 轮只读审计者，严格依据 [`AGENTS.md`](file:///tmp/ticket-review-9svpv_dg/AGENTS.md) 与 [`.agents/skills/audit-ticketing-module/SKILL.md`](file:///tmp/ticket-review-9svpv_dg/.agents/skills/audit-ticketing-module/SKILL.md) 执行审计六步法，逐条复核 [`evidence/changes.patch`](file:///tmp/ticket-review-9svpv_dg/evidence/changes.patch)、[`evidence/previous-agy.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-agy.md)、[`evidence/previous-astra.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-astra.md)、[`evidence/previous-fixes.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-fixes.md) 与 [`evidence/previous-gate.log`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-gate.log)，并排查 `M1`~`M7` 全仓残余缺陷。

---

## 一、提交基线、门禁实测与代码精简性核查（Step 1）

- **基线与变更规模**：
  - 声明基线提交：`d7578dfc2fdb31c26e8a19af6c8722d5e14d40ac`（本审计工作区 `/tmp/ticket-review-9svpv_dg` 为无 `.git` 的只读快照副本，无法直接核验提交 SHA，全量改动依据 [`evidence/changes.patch`](file:///tmp/ticket-review-9svpv_dg/evidence/changes.patch)，共 25 个文件、`+1439 / -207` 行）。
- **门禁实测结果**（当前审计目录实际执行 `./gradlew checkstyle testDebugUnitTest lintDebug countLoc --offline`，与 [`evidence/previous-gate.log`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-gate.log) 一致）：
  - `checkstyle`：通过（0 错误、0 警告）；最长生产 Java 文件为 [`Event.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/model/Event.java)（587 行）与 [`EntityMappers.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java)（564 行），全部满足 `<= 600` 行约束。
  - `testDebugUnitTest`：**17 个测试类、92 个用例**全部通过（0 失败、0 错误、0 跳过；较第 1 轮新增 `RoundOneAuditRemediationTest` 等 5 个测试方法）。
  - `lintDebug`：通过（0 错误、1 条 Manifest `DataExtractionRules` 警告）。
  - `countLoc`：`app/src/main/java` 共 97 个文件、**10,860 有效代码行**（满足 `> 1500` 行红线）；`app/src/test/java` 共 18 个文件、5,991 有效代码行。
- **分层依赖与工程红线核查**：
  - `model/`、`dto/`、`exception/`、`repository/`、`gateway/`、`service/` **零 `import android.*`**；
  - 全仓主代码零 `TODO`/`FIXME`、`@SuppressWarnings`、`@SuppressLint`、`CHECKSTYLE:OFF`；
  - `ui/` 包零 `.database()`、零 `Repository` 直接调用；全部输入框/下拉框均已通过 [`UiForms.addField`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/ui/common/UiForms.java#L75-L90) 配备持久可见字段标签；核心金额全量走 `Money`（`BigDecimal`）。
- **独立复现说明**：下文所有标注 **`已复现`** 的条目，均在仓库外临时目录（`/tmp/repro_round2`）以公开 API 编译运行独立 Java 复现程序，链接 `app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes` 与 `android-35/android.jar` 实测取得输出（完成后已删除临时目录）。

---

## 二、对上一轮双 Agent 报告、处置记录与历史审计的逐条复验（Step 2）

对照 [`docs/audits/M1.md`](file:///tmp/ticket-review-9svpv_dg/docs/audits/M1.md)、[`docs/audits/M4-M7.md`](file:///tmp/ticket-review-9svpv_dg/docs/audits/M4-M7.md) 以及上一轮 [`previous-agy.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-agy.md)、[`previous-astra.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-astra.md) 与 [`previous-fixes.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-fixes.md)（本轮无 `self-review`），逐项复验结果如下：

| 上轮处置项 | 核验结论 | 残余问题 / 回归说明 |
| :--- | :--- | :--- |
| **Astra #1** Room 非破坏性迁移 (`v1->v2->v3`) | **未闭环，引入 2 处高危回归** | 1）`MIGRATION_2_3` 创建空 `runtime_state` 表后未回填 `demo_seed_complete=true`，导致所有从 v1/v2 升级的数据库在首次启动 `seedDemoDataIfEmpty()` 时被 `clearAllTables()` **整库清空**（**发现 #1，`已复现`**）；2）前序版本 Room 已为 `version = 3`（不含 `RuntimeStateEntity`），本轮新增 `RuntimeStateEntity` 并移除 `fallbackToDestructiveMigration()` 却未升至 `version = 4` 与补充 `MIGRATION_3_4`，旧 v3 安装包升级将直接启动崩溃（**发现 #2，`源码核对`**）。 |
| **Astra #2** 重启时钟回拨 (`clock_offset`) | **主干已修复，1 处轻量并发/原子性残余** | 正常单线程推进与重启新建 `MutableAppClock` 已不回拨；但 `MutableAppClock.advance` 在无互斥锁下先改内存再调 `offsetSaver`，并发推进可乱序覆写较小偏移，持久化异常时内存偏移未回滚（**发现 #4，`源码核对`**）。 |
| **Astra #3** 重启丢失已扣款待回调托管状态 | **部分修复，3 处残余** | 仅覆盖 `OrderStatus.PENDING`，`OrderStatus.CLOSED` 订单在迟到扣款后、回调前重启仍丢失 `PAID` 状态与余额；公开方法 `rehydrateOrderSession(Order, String)` 放行纯空白 `txn` 与跨单重复 `txn`；`captureEscrowPayment` 在 `observer` 抛异常时破坏失败原子性（**发现 #3，`已复现`**）。 |
| **Astra #4** 购票同意书默认未勾选 (`AC-19`) | **彻底修复** | [`ClientDashboardActivity.java:352-354`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/ui/client/ClientDashboardActivity.java#L352-L354) 默认 `false`，有票/售罄两路径单测均已验证。 |
| **Astra #5** 管理员查活动详情记录 `ADMIN_QUERY_SENSITIVE` | **彻底修复** | [`EventService.queryEventDetailForAdmin`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/service/EventService.java#L141-L150) 统一鉴权留痕，[`AdminConsoleActivity.java:125,169,269-280`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/ui/admin/AdminConsoleActivity.java#L269-L280) 全卡片接入且普通列表刷新零冗余日志。 |
| **Gemini #1** `DaoOrderRepository` 反向退款校验 + 去遮蔽 | **彻底修复** | [`PersistenceIntegrityValidator.verifyRefundedOrderMatchesTicket`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L125-L144) 双向对称，单因子测试已拆开验证 `verifyTicketUpdateMonotonicity` 与反向订单拦截。 |
| **Gemini #2** `EventService.auditEvent` 异常顺序 | **彻底修复** | [`EventService.java:99-103`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/service/EventService.java#L99-L103) 先走 `transitStatus` 再检 `eventTime.isAfter(now)`。 |
| **Gemini #3** `UiForms.parseOptionalDateTime` 上界与 `U+3000` | **彻底修复** | 已改为 `LocalTime.MAX` 与 `optionalTrimmed`，回归覆盖 `.999999999`、次日零点及 `" \u3000 "`。 |
| **Gemini #4 + Astra 归属** 取消 `PENDING`/迟到回调明细与操作人归属 | **彻底修复** | [`WaitlistService.formatRefundAudit`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/service/WaitlistService.java#L128-L130) 统一 `paid/fee/refunded`，取消路径操作人统一归属 `Organizer`，迟到回调两个入口均输出金额明细。 |
| **Gemini #5** `assignInspectorByUsername` 鉴权顺序 | **彻底修复** | [`EventService.java:215-228`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/service/EventService.java#L215-L228) 已移入事务内 `organizer` 与 `ownedEvent` 校验之后。 |
| **Gemini #6** 时钟双次清理 / 静止 `FINISHED` / 搜索框污染 | **彻底修复** | `syncDueDeadlinesOnRender` 消除紧邻二次清理，静止 `FINISHED` 场次按待办条件进事务，搜索条件先校验再落字段。 |
| **Gemini #7** `Ticket.recordRefund` / `rehydrate` / 日志测试补强 | **基本修复，残留小项覆盖盲区** | `recordRefund` 失败原子性与 6 态 `refundedAmount`/`refundFee` 往返已补齐；但 `r2_6` 自动候补退费日志明细、`REJECTED -> PENDING_REVIEW` 费率锁与升级启动无损测试仍缺（**发现 #5，`源码核对`**）。 |
| **Astra §3 #1** `Ticket.assignSeatAndQrCode` 原子入 `UNUSED` | **彻底修复** | [`Ticket.java:223-237,279-282`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/model/Ticket.java#L223-L237) 原子置 `UNUSED` 并禁 `transitState(UNUSED)` 旁路，与 `UML/class_diagram.puml:203` 一致。 |
| **Astra §3 #2** `DaoEventRepository.save` 待审费率锁校验 | **彻底修复** | [`PersistenceIntegrityValidator.java:77-86`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java#L77-L86) 对 `DRAFT/REJECTED -> PENDING_REVIEW` 强检三项当前费率。 |
| **Astra §3 #3** `EventSnapshot` `soldCount <= canceledSoldCount` | **彻底修复** | [`EventSnapshot.java:105-108`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/model/EventSnapshot.java#L105-L108) 拦截 `1/0`，保留 `1/1` 与 `0/1` 无损往返。 |
| **Astra §3 #4** `TicketOrderService.submitOrder` 自然过期清扫 | **彻底修复** | 已在独立复现中实测含候补排队场景（`CHECK_NATURAL_EXPIRY_WAITLIST: expiredBuyStatus=CLOSED b3TicketStatus=UNUSED b4OrderMode=WAITLIST`），自然过期先释放预占并递补候补，不发生插队。 |
| **Astra §3 #5** `seedDemoDataIfEmpty` 半途中断自愈 | **半途中断已修，但升级路径反被误伤** | 事务包裹与 `demo_seed_complete` 解决了半途中断；但因升级路径缺该标记而误判整库为“未完成播种”并清库（见 **发现 #1**）。 |
| **Astra §3 #6** `MutableAppClock.advance` 溢出保护 | **彻底修复** | `Long.MAX_VALUE` 秒溢出统一转 `ValidationException` 且不污染时钟/不触发监听。 |
| **Astra §3 #7** 含逗号图片 URL 换行分隔 + 弹窗校验失败不关闭 | **彻底修复** | `UiForms.formatImageUrls`/`parseImageUrls` 与 `OrganizerViewRenderer.showDraftDialog` 的 `setOnShowListener` 已落实。 |
| **规则待确认项克制修正** | **已落实** | [`M4ToM7RoundTwoAuditRegressionTest.java:189-192`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/service/M4ToM7RoundTwoAuditRegressionTest.java#L189-L192) 已移除对待审撤回违约金写死 `Money.ZERO` 的策略断言。 |

---

## 三、公开入口穷举、失败原子性与持久化往返核查（Step 3 & Step 4）

- **领域模型（M1）**：逐一核对 `Ticket`、`Order`、`Event`、`EventSnapshot`、`EventRevision`、`PlatformRule`、`EventSettlement`、`AuditLog`、`Comment`、`WaitlistEntry` 全部公开构造器、工厂、状态跃迁与 `rehydrate` 入口：
  - `Ticket.assignSeatAndQrCode` / `fulfillFromWaitlist` / `transitState` / `recordRefund` / `rehydrate` 不变式已闭环，失败原子性与 6 态往返验证通过；
  - `EventSnapshot` 与 `EventRevision` 闭环，`DRAFT`/`REJECTED -> PENDING_REVIEW` 费率锁旁路已封堵。
- **网关与持久化层（M2）**：
  - 核对 [`TicketingRoomDatabase`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java) 与编译生成的 [`TicketingRoomDatabase_Impl.java`](file:///tmp/ticket-review-9svpv_dg/app/build/generated/ap_generated_sources/debug/out/com/courseproj/ticketing/infra/db/TicketingRoomDatabase_Impl.java#L65-L101)：确认 `MIGRATION_1_2` 与 `MIGRATION_2_3` 的 DDL 列类型、可空性与主键定义与生成表结构完全一致，但发现 **版本 `3` 复用崩溃（发现 #2）** 及 **迁移后首次启动整库清空（发现 #1）**；
  - 核对 [`MockEscrowPaymentGateway`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java) 全部公开入口，发现 `rehydrateOrderSession(Order, String)` 与 `captureEscrowPayment` 3 处残余缺陷（**发现 #3**）。
- **核心服务与容器（M3~M7）**：
  - 核对 7 大 Service 全部公开方法与 `AppContainer`、`MutableAppClock`、`UiForms`、`UiKit` 及 4 类角色 Activity，未发现新的权限绕过、锁顺序反转或纯 Java 层违规；发现 `MutableAppClock.advance` 持久化并发/原子性小缺口（**发现 #4**）。

---

## 四、本轮审计发现明细（Step 5 & Step 6）

### 发现 #1：`MIGRATION_2_3` 未回填 `demo_seed_complete`，导致所有 v1/v2 升级上来的历史数据库在首次启动 `AppContainer.seedDemoDataIfEmpty()` 时被整库清空

- **优先级**：**高**
- **精确位置**：
  - [`TicketingRoomDatabase.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java#L71-L87)
  - [`AppContainer.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/di/AppContainer.java#L136-L147) & [`L205-L212`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/di/AppContainer.java#L205-L212)
  - [`TicketingApplication.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/TicketingApplication.java#L15-L16)
- **证据等级**：**`已复现`**
- **触发输入条件**：
  - 设备已存在完整的旧版（v1 或 v2）本地数据库（含 5 个演示账号、历史活动、自注册用户 `legacy_v2_user`、100.00 退 95.00 门票与只追加审计日志，但尚无 `runtime_state` 表中的 `demo_seed_complete` 键）；
  - 升级安装新版并按 [`TicketingApplication.onCreate()`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/TicketingApplication.java#L15-L16) 顺序执行 `new AppContainer(...)` 与 `seedDemoDataIfEmpty()`。
- **实际结果 vs 预期结果**：
  - **实际结果（独立公开 API 实测输出）**：
    ```text
    REPRO_1_V2_UPGRADE_WIPE: demoSeedKeyPresent=false legacyUserSurvives=false legacyEventSurvives=false legacyTicketSurvives=false logsBefore=12 logsAfter=21
    ```
    `MIGRATION_2_3` 建好空表 `runtime_state` 并无损回填了 `tickets.refunded_amount`，但紧随其后的 `seedDemoDataIfEmpty()` 因 `isDemoSeedComplete()` 强制要求 `demo_seed_complete == "true"` 返回 `false`，又命中 `hasAnyDemoUser() == true`，随即触发 `clearStorageAction.run()`（生产环境即 `roomDb.clearAllTables()`），**将迁移保留下来的全部历史用户、活动、订单、退票手续费记录与不可篡改审计日志彻底销毁并重建为全新空白演示库**，完全抵消了 Astra #1 的非破坏性迁移修复。
  - **预期结果（最小精简修复）**：
    - 在创建 `runtime_state` 的迁移（见发现 #2 拆分后的 `MIGRATION_3_4`）中，对已存在完整历史数据的库自动写入完成标记（例如当 5 个预置账号齐全且已存在非草稿活动 `status IN ('PUBLISHED','FINISHED','CANCELED')` 或已存在订单/审计记录时 `INSERT OR IGNORE INTO runtime_state(state_key, state_value) VALUES('demo_seed_complete', 'true')`）；
    - 同时在 `AppContainer.isDemoSeedComplete()` 中兼容“无 `demo_seed_complete` 但 5 账号齐全且存在已发布/完结/取消活动或订单”的既有完整库（自动补写 `demo_seed_complete="true"` 而不清库），同时保留“仅有 5 账号 + 1 条草稿的半途中断”继续自愈。
- **最小可区分回归断言建议**：
  - 构造不含 `demo_seed_complete` 的完整 v2 历史库（含 5 演示账号、已发布活动、自注册用户、100.00 退 95.00 票及审计日志），调用 `simulateV2ToV3TicketBackfill()` 后新建 `AppContainer(db, new MutableAppClock(ZoneOffset.UTC), db::clearAll)` 并执行 `seedDemoDataIfEmpty()`，断言历史用户 ID、活动 ID、票 ID（`refundedAmount=95.00`, `refundFee=5.00`）与原审计日志 ID 全部健在，同时保留半途中断（5 账号 + 1 草稿）自愈测试仍通过。

---

### 发现 #2：新增 `RuntimeStateEntity` 表却沿用已有 `version = 3` 且移除 `fallbackToDestructiveMigration()`，已安装上一轮 v3 APK 的设备升级将直接启动崩溃

- **优先级**：**高**
- **精确位置**：
  - [`TicketingRoomDatabase.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java#L36-L50) & [`L112-L119`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java#L112-L119)
  - [`evidence/changes.patch`](file:///tmp/ticket-review-9svpv_dg/evidence/changes.patch#L777-L786)
  - [`TicketingRoomDatabase_Impl.java`](file:///tmp/ticket-review-9svpv_dg/app/build/generated/ap_generated_sources/debug/out/com/courseproj/ticketing/infra/db/TicketingRoomDatabase_Impl.java#L65-L100)
- **证据等级**：**`源码核对`**
- **触发输入条件**：
  - 模拟器/测试机已安装第 1 轮修前版本的 Debug APK（其 `TicketingRoomDatabase` 已是 `version = 3`，包含 `tickets.refunded_amount`，但**不包含 `runtime_state` 表**，且 `room_master_table` 记录的是旧 v3 哈希）；
  - 覆盖安装当前版本 APK 并启动应用。
- **实际结果 vs 预期结果**：
  - **实际结果**：当前代码在 `@Database(entities = {..., RuntimeStateEntity.class}, version = 3)` 中新增了实体表，Room 生成的新 `identity_hash` 已变为 `dcfa33d7d7362f37d033b6e5a853e5f7`（[`TicketingRoomDatabase_Impl.java:100`](file:///tmp/ticket-review-9svpv_dg/app/build/generated/ap_generated_sources/debug/out/com/courseproj/ticketing/infra/db/TicketingRoomDatabase_Impl.java#L100)），同时 `createPersistent` 已移除 `.fallbackToDestructiveMigration()`。打开已有 v3 库时 `oldVersion == newVersion == 3`，Room 跳过 `MIGRATION_2_3`，在 `RoomOpenHelper.checkIdentity` 阶段检测到哈希不匹配且 `runtime_state` 表缺失，**立即抛出 `IllegalStateException` 导致应用冷启动崩溃**。
  - **预期结果（最小精简修复）**：
    - 将 `@Database(..., version = 4)` 升至 `4`；
    - `MIGRATION_2_3` 专注 `v2 -> v3` 的 `tickets.refunded_amount` 新增与回填；
    - 新增 `MIGRATION_3_4` 创建 `runtime_state` 表并按发现 #1 回填已存在完整库的 `demo_seed_complete = 'true'`；
    - `createPersistent` 注册 `.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)`，使 v1、v2、旧 v3 三条路径全部无损平滑升级至 v4。
- **最小可区分回归断言建议**：
  - 在 `EntityMapperAndIntegrityTest` 中断言 `TicketingRoomDatabase` 声明 `version = 4` 并注册 `addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)`，并通过 `SupportSQLiteDatabase` 代理分别回放 `MIGRATION_1_2`、`MIGRATION_2_3`、`MIGRATION_3_4` 核验 SQL 精确覆盖列回填、建表与种子完成标记回填。

---

### 发现 #3：`MockEscrowPaymentGateway` 重启水合遗漏已关单 `CLOSED` 的银行迟到扣款，且公开水合入口与 `captureEscrowPayment` 存在不变式绕过与失败原子性缺陷

- **优先级**：**中**
- **精确位置**：
  - [`MockEscrowPaymentGateway.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L236-L253)（`captureEscrowPayment`）
  - [`MockEscrowPaymentGateway.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java#L422-L460)（`rehydrateOrderSession`）
- **证据等级**：**`已复现`**
- **触发输入条件**：
  1. **迟到扣款重启丢失**：订单 `O1`（`100.00`）超时关单进入 `OrderStatus.CLOSED`，随后银行迟到扣款成功（`captureEscrowPayment(O1, "TXN-LATE-CLOSED-1")`），`runtime_state` 已写入 `escrow_captured:<O1>`；在 `onPaymentSuccess` 业务回调到达前进程重启；
  2. **公开水合入口绕过**：直接调用 `rehydrateOrderSession(pendingOrder, "   ")`（纯空白串），或对两个不同订单水合同一 `transactionId` `"TXN-DUP"`；
  3. **监听器异常破坏失败原子性**：`capturedPaymentObserver` 抛出异常时调用 `captureEscrowPayment("O-FAIL", "TXN-FAIL-1")`。
- **实际结果 vs 预期结果**：
  - **实际结果（实测输出）**：
    ```text
    REPRO_3A_CLOSED_CAPTURE_RESTART: orderStatus=CLOSED captured=true persistedCapture=TXN-LATE-CLOSED-1 statusBefore=PAID statusAfter=CLOSED balBefore=220.00 balAfter=120.00 capTxnAfter=EMPTY
    REPRO_3B_REHYDRATE_BYPASS: blankTxnStatus=PAID blankTxnId=[   ] blankBal=100.00 dupTxnO1=TXN-DUP dupTxnO2=TXN-DUP
    REPRO_3C_OBSERVER_ATOMICITY: caught=[Simulated DB write failure] statusAfterThrow=PAID balanceAfterThrow=100.00
    ```
    1. `L430-433` 仅判断 `order.getStatus() == OrderStatus.PENDING`，导致 `CLOSED` 订单已持久化到 `runtime_state` 的银行迟到扣款在重启后被丢弃，会话退回 `CLOSED`、托管余额凭空少 `100.00`、`capturedTransactionId` 变空；
    2. `rehydrateOrderSession` 未对 `capturedPendingTxn` 执行 `optionalTrimmed(...)`，也未在写入 `orderIdByTransactionId` 前调用 `assertTransactionIdUnusedByOtherOrder(orderId, txn)`；
    3. `captureEscrowPayment`（`L236-252`）先改写内存 `sessions`、`orderIdByTransactionId` 与 `escrowBalance`，最后才调 `observer.accept`，一旦持久化失败即造成内存与数据库分裂。
  - **预期结果（最小精简修复）**：
    1. `rehydrateOrderSession` 将 `bankCapturedPending` 扩展为 `(order.getStatus() == OrderStatus.PENDING || order.getStatus() == OrderStatus.CLOSED) && !cleanCaptured.isEmpty()`（其中 `cleanCaptured = optionalTrimmed(capturedPendingTxn)`）；
    2. `rehydrateOrderSession` 在 `txn != null` 时先执行 `assertTransactionIdUnusedByOtherOrder(orderId, txn)` 再提交余额与会话；
    3. `captureEscrowPayment` 先调用 `observer.accept(cleanOrderId, cleanTxnId)`（或失败时在 `catch` 块还原），再提交 `sessions`、`orderIdByTransactionId` 与 `escrowBalance`。
- **最小可区分回归断言建议**：
  - 单因子 1：`CLOSED` 订单执行 `captureEscrowPayment` 后重建 `AppContainer`，断言会话仍为 `PAID`、`capturedTransactionId` 等于原流水号、托管余额包含该笔 `100.00`；
  - 单因子 2：`rehydrateOrderSession(pendingOrder, "   ")` 断言会话仍为 `CREATED`、`transactionId == null`、余额为 `0.00`；两笔订单水合重复 `txnId` 断言抛 `RuleViolationException` 且第二笔未写入、余额不变；
  - 单因子 3：注入抛异常的 `capturedPaymentObserver` 调用 `captureEscrowPayment`，断言抛异常后会话仍为 `CREATED` 且 `escrowBalance` 为 `0.00`。

---

### 发现 #4：`MutableAppClock.advance` 在无互斥保护下持久化时钟偏移，存在并发乱序覆写与持久化失败污染内存风险

- **优先级**：**低**
- **精确位置**：[`MutableAppClock.java`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/di/MutableAppClock.java#L57-L70) & [`L82-L91`](file:///tmp/ticket-review-9svpv_dg/app/src/main/java/com/courseproj/ticketing/di/MutableAppClock.java#L82-L91)
- **证据等级**：**`源码核对`**
- **触发输入条件**：
  1. 两线程并发调用 `clock.advance(Duration.ofMinutes(16))`，线程 A 算出 `16m` 后在 `saver.accept(16m)` 前被挂起，线程 B 算出 `32m` 并落库 `32m`，随后线程 A 恢复执行 `saver.accept(16m)`；
  2. 或 `offsetSaver` 写入 `runtime_state` 时抛异常。
- **实际结果 vs 预期结果**：
  - **实际结果**：并发下 `runtime_state` 中的 `clock_offset` 被较小的 `16m` 反向覆写（违背该类 Javadoc 声明的 `Thread-safe monotonic` 承诺，重启后时钟回拨 16 分钟）；持久化异常时内存 `offset` 已被推进但磁盘未保存且 `onAdvanceListener` 未执行。
  - **预期结果（最小精简修复）**：使用私有锁对象（或 `synchronized` 保护偏移计算与 `offsetSaver.accept(candidate)`，先成功保存再写入 `offset`，释放锁后再调用 `onAdvanceListener`），确保单调落库与失败原子性（改动 < 12 行）。
- **最小可区分回归断言建议**：给 `MutableAppClock` 注入抛异常的 `offsetSaver`，断言 `advance(Duration.ofMinutes(10))` 抛异常后 `isSimulated()` 仍为 `false` 且不触发 `onAdvanceListener`。

---

### 发现 #5（测试质量）：新增回归测试无测试遮蔽或断言退化，但存在 3 处残余覆盖缺口（Step 5）

- **优先级**：**低**
- **精确位置**：
  - [`M4ToM7RoundTwoAuditRegressionTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/service/M4ToM7RoundTwoAuditRegressionTest.java#L276-L289)
  - [`EntityMapperAndIntegrityTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java#L1764-L1769)
  - [`DomainModelTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/model/DomainModelTest.java#L1926-L1987)
- **证据等级**：**`源码核对`**
- **核查明细**：
  - **正向确认**：逐条核对 [`evidence/changes.patch`](file:///tmp/ticket-review-9svpv_dg/evidence/changes.patch) 中 4 个测试类的全部新增与修改 `assertThrows`：
    - 第 1 轮发现的 `verifyTicketUpdateMonotonicity` 测试遮蔽已彻底消除；
    - 本轮全部新增反例均遵循**单因子反例原则**，并配套了异常后原对象状态/字段保持断言；
    - 无原有业务断言退化（移除的 `Money.ZERO` 断言属于按 Astra 意见收回的未敲定业务口径）。
  - **残余覆盖缺口**：
    1. `M4ToM7RoundTwoAuditRegressionTest#forwardClockDueCleanupsAndPendingOrdersOnFinishedEvents_r2_6`（`L276-289`）仍未断言自动退费后的 `WAITLIST_PROCESS`（`REFUNDED_UNFILLED`）日志包含 `paid=200.00, fee=0.00, refunded=200.00` 与操作人 `SYSTEM`；
    2. `EntityMapperAndIntegrityTest` 对 `PENDING_REVIEW` 费率锁仅覆盖了 `DRAFT -> PENDING_REVIEW`，建议补一条 `REJECTED -> PENDING_REVIEW` 单因子用例；
    3. `DomainModelTest#verifyTicketRefundRehydrateBounds` 未补负数 `refundedAmount`（如 `Money.of("-0.01")`）反例。

---

## 五、规则待确认项汇总（延续保留，无新增）

以下 5 项已在历史审计中登记为 **`规则待确认`**，当前测试集均未对其进行硬编码策略断言，继续交由用户确认口径后再固化：
1. 未发布活动（`DRAFT`/`PENDING_REVIEW`/`REJECTED`）取消/撤回是否计收违约赔偿金；
2. 极端微额票池（如 `0.01` 元、容量 `1`）按百分比舍入至 `0.00` 元时的赔偿递增下限规则；
3. 活动已开演但 0 人检票时是否允许组织方调用 `delayEvent` 推迟；
4. 同一有效持票参与者对同一已完结活动是否允许多条追评；
5. 已开演但未过检票日零点的 `PUBLISHED` 活动在 `searchEventsForParticipant` 中是否继续展示。

---

## 六、已核对范围清单

- **基线、前序证据与文档**：[`AGENTS.md`](file:///tmp/ticket-review-9svpv_dg/AGENTS.md)、[`.agents/skills/audit-ticketing-module/SKILL.md`](file:///tmp/ticket-review-9svpv_dg/.agents/skills/audit-ticketing-module/SKILL.md)、[`evidence/changes.patch`](file:///tmp/ticket-review-9svpv_dg/evidence/changes.patch)、[`evidence/previous-agy.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-agy.md)、[`evidence/previous-astra.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-astra.md)、[`evidence/previous-fixes.md`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-fixes.md)、[`evidence/previous-gate.log`](file:///tmp/ticket-review-9svpv_dg/evidence/previous-gate.log)、[`docs/audits/M1.md`](file:///tmp/ticket-review-9svpv_dg/docs/audits/M1.md)、[`docs/audits/M4-M7.md`](file:///tmp/ticket-review-9svpv_dg/docs/audits/M4-M7.md)、[`UML/class_diagram.puml`](file:///tmp/ticket-review-9svpv_dg/UML/class_diagram.puml)。
- **M1 领域模型**：`Ticket`、`Order`、`Event`、`EventSnapshot`、`EventRevision`、`PlatformRule`、`EventSettlement`、`AuditLog`、`Comment`、`WaitlistEntry`。
- **M2 存储与网关**：`TicketingRoomDatabase`、`TicketingRoomDatabase_Impl`（Room 编译生成产物）、`RoomTicketDatabase`、`InMemoryTicketDatabase`、`TicketDatabase`、`RuntimeStateEntity`、`SettlementDao`、`DaoCoreRepositories`、`DaoGovernanceRepositories`、`EntityMappers`、`PersistenceIntegrityValidator`、`PersistenceMutationGuards`、`MockEscrowPaymentGateway`。
- **M3~M6 业务服务**：`AuthService`、`SettlementService`、`EventService`、`WaitlistService`、`TicketOrderService`、`CheckInService`、`CommentService`。
- **M7 装配与 UI**：`TicketingApplication`、`AppContainer`、`MutableAppClock`、`UiForms`、`UiKit`、`MainActivity`、`ClientDashboardActivity`、`OrganizerViewRenderer`、`ScannerTerminalActivity`、`AdminConsoleActivity`。
- **测试集**：全量 17 个测试类（92 个 JUnit 用例实测通过），逐行复核 [`EntityMapperAndIntegrityTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/infra/EntityMapperAndIntegrityTest.java)、[`DomainModelTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/model/DomainModelTest.java)、[`DomainAuditRegressionTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/model/DomainAuditRegressionTest.java)、[`M4ToM7RoundTwoAuditRegressionTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/service/M4ToM7RoundTwoAuditRegressionTest.java) 与 [`RoundOneAuditRemediationTest.java`](file:///tmp/ticket-review-9svpv_dg/app/src/test/java/com/courseproj/ticketing/service/RoundOneAuditRemediationTest.java)。

AUDIT_COMPLETE
