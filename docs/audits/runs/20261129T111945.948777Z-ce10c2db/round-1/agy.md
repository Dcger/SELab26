# M3 认证、规则治理与资金结算模块审计报告（第 1/2 轮）

## 一、提交基线、变更范围与核查执行摘要

- **审计范围**：`M3` 认证、规则治理与资金结算模块（`AuthService`、`SettlementService`、`DomainConstants` 及单测 `AuthAndSettlementServiceTest`）。
- **基线提交**：`4ad3a614be67c0b3cd048a4d203ac0188fec033b`（当前只读审计快照目录不含 `.git`，已逐行核对 [changes.patch](file:///tmp/ticket-review-obz9lpuf/evidence/changes.patch) 与工作区源码完全一致）。
- **变更文件清单**（共 4 个文件）：
  1. [DomainConstants.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/model/DomainConstants.java#L53-L58)：新增 `DEFAULT_INSPECTOR_DEVICE_PREFIX` 与 `PASSWORD_SALT_BYTES`。
  2. [AuthService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/AuthService.java#L1-L287)：实现注册（公安实名模拟）、加盐 SHA-256 登录、RBAC 鉴权与认证解析辅助方法。
  3. [SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L1-L409)：实现全局规则配置、场次资金结算、脱敏按日统计、管理员敏感票券查询与审计日志检索。
  4. [AuthAndSettlementServiceTest.java](file:///tmp/ticket-review-obz9lpuf/app/src/test/java/com/courseproj/ticketing/service/AuthAndSettlementServiceTest.java#L1-L454)：新增 4 个 JUnit 4 测试方法。
- **门禁与复现执行结果**：
  - 在工作区执行 `./gradlew checkstyle testDebugUnitTest --offline --rerun-tasks`：**全部通过**（22 个任务实际执行；9 个测试类共 41 个用例通过，其中 `AuthAndSettlementServiceTest` 4 个用例全过，Checkstyle 0 警告 0 错误）。
  - 下文标注 **`已复现`** 的条目均通过工作区外临时 Java 程序链接 `app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes` 实际编译运行观测到输出（运行后已清理临时目录，未改动工作区任何文件）。
- **分层与纯 Java 隔离检查（`AGENTS.md` §2 / §4）**：
  - `AuthService.java`、`SettlementService.java`、`DomainConstants.java` **零 `import android.*`**，100% 纯 Java 17，无 `TODO`/`FIXME`、无 `@SuppressWarnings`、无裸类型、无 `float`/`double` 金额运算。
  - **低优先级架构注记**：`AuthService.java:12` 与 `SettlementService.java:12` 直接导入了 `com.courseproj.ticketing.infra.db.TicketDatabase` 接口（该接口自身为纯 Java 接口且与 `UML/component_diagram.puml` 的 `AuthMod/SettlementRule ..> DBAccess`、`AGENTS.md` §5.1 “`M3` 允许依赖 `M1`, `M2`”一致，但与 §2 “`service -> repository(接口)`”的包名归属描述略有出入，仅作备忘，不构成功能缺陷）。

---

## 二、历史审计报告对照复验

- `docs/audits/` 当前仅存 [M1.md](file:///tmp/ticket-review-obz9lpuf/docs/audits/M1.md)，`evidence/` 无第 2 轮前序报告（`previous-*`）。
- 核对 `M1.md` 中与 `M3` 直接相关的历史问题与待确认口径：
  1. **双 ID 语义统一**（`M1.md` 二.3）：`AuthService` 注册后 `Organizer.organizerId == userId`、`Inspector.inspectorId == userId`、`PlatformAdmin.adminId == userId`，`SettlementService` 按 `event.getOrganizerId()` 匹配 `caller.getUserId()` 与 `findOrganizerById(...)`，语义一致。
  2. **跨越活动完结时刻待超时关单**（`M1.md` 本轮复核表第 2 项）：`M1` 已放开 `PUBLISHED -> FINISHED` 后通过 `releaseOneReservedSeat()` 释放 `reservedCount`；但本轮发现 `M3` 的 `SettlementService.settleEventFunds` **遗漏了对 `reservedCount > 0` 及 `OrderStatus.PENDING` 订单的拦截**（见下文发现 #1）。
  3. **未发布活动撤回是否计收违约赔偿**（`M1.md` 待确认口径 #1）与 **微额票池分位舍入下限**（`M1.md` 待确认口径 #2）：`M3` 未强行固化未确认口径；同时 `settleEventFunds` 对未发布取消草稿的结算归属与该口径耦合，已归入下文“规则待确认”。

---

## 三、公开入口穷举与审计核对清单

| 服务类 | 已核对的全部 `public` 入口 | 结论摘要 |
| :--- | :--- | :--- |
| [AuthService](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/AuthService.java) | 构造器 `(TicketDatabase, ThirdPartyAuthGateway)`、`(TicketDatabase, ThirdPartyAuthGateway, Clock)`；`register(...)`、`login(...)`、`assertRole(...)`、`requireAuthenticatedUser(...)`、`requireAuthenticatedRole(...)`、`hashPassword(...)` | `register` 强制公安实名与原子写库+审计；但 `login` / `requireAuthenticatedUser` / `requireAuthenticatedRole` / `assertRole` 四个入口未守卫 `realNameVerified == true`（见发现 #3）。 |
| [SettlementService](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java) | 构造器 `(TicketDatabase, AuthService)`、`(TicketDatabase, AuthService, Clock)`；`configureRules(...)`、`getCurrentRule()`、`settleEventFunds(...)`、`viewDesensitizedStats(...)`、`adminQueryEventTickets(...)`、`queryAuditLogs(...)` | `settleEventFunds` 遗漏 `reservedCount`/`PENDING` 订单与 `PAID` 订单托管对账（见发现 #1、#2）；`configureRules` / `viewDesensitizedStats` / `adminQueryEventTickets` / `queryAuditLogs` 权限与审计主流程正确，存在若干测试覆盖盲区（见发现 #4、#5）。 |

---

## 四、本轮审计发现

### 发现 #1：`settleEventFunds` 未拦截存在未结清 `PENDING` 订单或 `reservedCount > 0` 的活动，导致过早永久结算

- **优先级**：**高**
- **精确位置**：[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L127-L149)、[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L303-L349)
- **证据等级**：**`已复现`**
- **触发输入条件**：
  1. `FINISHED` 场景：容量 2 的已发布活动 `E-RES` 售出 1 张票（`CHECKED_IN`，`soldCount = 1`），另有 1 笔未支付 `BUY` 订单 `O-PEND` 处于 `OrderStatus.PENDING`（`reservedCount = 1`）。活动按 `M1` 允许的路径转入 `EventStatus.FINISHED`（尚未执行 `sweepExpiredOrders`），管理员调用 `settleEventFunds(adminId, "E-RES", now)`。
  2. `CANCELED` 场景：容量 2 的已发布活动 `E-CANC-RES` 有 1 笔 `OrderStatus.PENDING` 订单（`reservedCount = 1`，`soldCount = 0`），活动转入 `EventStatus.CANCELED`，管理员调用 `settleEventFunds(adminId, "E-CANC-RES", now)`。
  3. 同理，对仅有 `OrderMode.WAITLIST` 且处于 `OrderStatus.PENDING` 的订单（此时 `reservedCount == 0`），活动进入 `FINISHED` 或 `CANCELED` 后直接调用 `settleEventFunds`。
- **实际结果 vs 预期结果**：
  - **实际结果（复现输出）**：
    - `REPRO_1A_FINISHED_WITH_RESERVED_AND_PENDING: settled=SET-... gross=100.00 reservedCount=1 pendingOrders=1`
    - `REPRO_1B_CANCELED_WITH_RESERVED_AND_PENDING: settled=SET-... net=-30.00 reservedCount=1 pendingOrders=1`
    - `computeSettleableGrossSales` 仅检查了 `waitlistRepository.findActiveQueueByEventOrdered`、票券状态和 `soldCount`，完全未检查 `event.getReservedCount() > 0` 或 `database.orderRepository().findByEventAndStatus(eventId, OrderStatus.PENDING)`，导致活动在仍有未关闭待支付/预占订单时即被永久结算（后续因 `EventSettlement` 唯一不可覆写，账目无法修正）。
  - **预期结果**：无论 `FINISHED` 还是 `CANCELED`，只要 `event.getReservedCount() > 0` 或存在 `OrderStatus.PENDING` 订单，均必须抛出 `RuleViolationException` 拒绝结算，并保持 `settlementRepository`、`organizer.totalSettledIncome`、`auditLogRepository` 原样不变。
- **最小可区分回归断言建议**：
  1. 单因子构造 `FINISHED` 活动（1 张 `CHECKED_IN` 票，1 笔 `PENDING` `BUY` 订单，`reservedCount = 1`），`assertThrows(RuleViolationException.class, () -> settlementService.settleEventFunds(...))`，随后断言无结算单落库、组织方 `totalSettledIncome` 与审计日志条数不变；将 `PENDING` 订单置 `CLOSED` 并 `releaseOneReservedSeat()` 后重试结算成功。
  2. 单因子构造 `CANCELED` 活动（`soldCount = 0`，1 笔 `PENDING` `WAITLIST` 订单，`reservedCount = 0`），同样断言抛出 `RuleViolationException` 且无副作用。

---

### 发现 #2：`settleEventFunds` 未核对 `OrderRepository` 中仍处于 `OrderStatus.PAID` 的未退款托管订单，存在账实不符风险

- **优先级**：**高**
- **精确位置**：[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L303-L349)（关联持久化允许态 [PersistenceMutationGuards.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L251-L258)、[PersistenceMutationGuards.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java#L307-L310)）
- **证据等级**：**`已复现`**
- **触发输入条件**：
  1. `CANCELED` 场景：已发布活动 `E-CANC-PAID` 售出 1 张 100.00 元票（订单 `O-PAID-C` 为 `OrderStatus.PAID`）；活动取消并释放 `soldCount = 0`、票券 `T-REF-C` 已标记 `TicketStatus.REFUNDED`，但订单 `O-PAID-C` 仍滞留 `OrderStatus.PAID`（`PersistenceMutationGuards.verifyTicketOrderEligibility` 允许 `REFUNDED` 票配 `PAID` 订单）。管理员调用 `settleEventFunds`。
  2. `FINISHED` 场景：活动 `E-FIN-WLPAID` 有 1 笔 `BUY` 已核验订单 `O-BUY-2B`（`PAID`）和 1 笔 `WAITLIST` 订单 `O-WL-2B`（仍为 `OrderStatus.PAID`），其 `WaitlistEntry` 为 `REFUNDED_UNFILLED`、票券 `T-WL-2B` 为 `WAITLIST_REFUNDED`。管理员调用 `settleEventFunds`。
- **实际结果 vs 预期结果**：
  - **实际结果（复现输出）**：
    - `REPRO_2A_CANCELED_WITH_PAID_ORDER: settled=SET-... gross=0.00 paidOrdersRemaining=1`
    - `REPRO_2B_FINISHED_WITH_UNREFUNDED_WAITLIST_ORDER: settled=SET-... gross=100.00 paidOrders=2`
    - `SettlementService` 全程未查询 `orderRepository`，在托管账户尚有未标记 `REFUNDED` 的 `PAID` 订单（买家款项未完成退款对账）或孤立 `PAID` 订单时直接完成结算。
  - **预期结果**：
    - `CANCELED` 活动结算前，`orderRepository().findByEventAndStatus(eventId, OrderStatus.PAID)` 必须为空，否则抛 `RuleViolationException`；
    - `FINISHED` 活动结算前，所有 `OrderStatus.PAID` 订单应与有效未退票集合（`UNUSED`/`CHECKED_IN`/`EXPIRED`）一一对应（`orderId` 集合一致且金额总和等于 `grossSales`），任何未对应有效票的滞留 `PAID` 订单均应抛 `RuleViolationException` 拦截结算。
- **最小可区分回归断言建议**：
  1. 单因子构造 `CANCELED` 活动，票券为 `REFUNDED`、`soldCount = 0`，唯独订单保持 `OrderStatus.PAID`，断言 `settleEventFunds` 抛 `RuleViolationException` 且无结算单/审计日志写入；将订单 `markPaidOrderRefunded()` 并保存后重试结算成功。
  2. 单因子构造 `FINISHED` 活动，存在 `WAITLIST_REFUNDED` 票对应 `OrderStatus.PAID` 候补单，断言 `settleEventFunds` 抛 `RuleViolationException` 且原状态不变。

---

### 发现 #3：`AuthService` 登录与认证鉴权公开入口未校验 `realNameVerified == true`，可绕过 `REQ-002` 实名准入不变式

- **优先级**：**中**
- **精确位置**：[AuthService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/AuthService.java#L142-L208)
- **证据等级**：**`已复现`**
- **触发输入条件**：
  - 通过合法领域构造器与仓储接口持久化一个未实名核验的账户：`new Participant("U-UNVER", "unver", auth.hashPassword("Pass#1"), "13800000099", false, NOW)`（或同等 `Organizer(..., false, ...)`，`Participant`、`Organizer`、`EntityMappers` 及 `UserRepository` 均合法接受 `realNameVerified = false`）。
  - 依次调用 `auth.login("unver", "Pass#1")`、`auth.requireAuthenticatedUser("U-UNVER")`、`auth.requireAuthenticatedRole("U-UNVER", UserRole.PARTICIPANT)`、`auth.assertRole(unverified, UserRole.PARTICIPANT)`。
- **实际结果 vs 预期结果**：
  - **实际结果（复现输出）**：
    - `REPRO_3_UNVERIFIED_LOGIN_AND_RBAC: loggedIn=U-UNVER verified=false authed=U-UNVER`
    - 四个公开认证/鉴权入口全部放行未实名账户，只有主注册入口 `register(...)` 设防，形成旁路绕过。
  - **预期结果**：依据 `REQ-002`（未通过公安实名认证不得使用平台账户购票或执行受保护业务），`login`、`requireAuthenticatedUser`、`requireAuthenticatedRole` 与 `assertRole` 在检测到 `!account.isRealNameVerified()` 时均应抛出 `AuthenticationException`。
- **最小可区分回归断言建议**：
  - 持久化 1 个密码哈希正确但 `realNameVerified = false` 的 `Participant`（及 `Organizer`），分别断言 `login`、`requireAuthenticatedUser`、`requireAuthenticatedRole`、`assertRole` 抛出 `AuthenticationException`。

---

### 发现 #4：`AuthAndSettlementServiceTest` 存在 `AC-18` 标称未测与关键防线分支零覆盖

- **优先级**：**中**
- **精确位置**：[AuthAndSettlementServiceTest.java](file:///tmp/ticket-review-obz9lpuf/app/src/test/java/com/courseproj/ticketing/service/AuthAndSettlementServiceTest.java#L61-L407)
- **证据等级**：**`源码核对`**
- **触发输入条件与缺口明细**：
  1. **`AC-18` 名实不符**：[AuthAndSettlementServiceTest.java:105-144](file:///tmp/ticket-review-obz9lpuf/app/src/test/java/com/courseproj/ticketing/service/AuthAndSettlementServiceTest.java#L105-L144) 方法名为 `configureRulesEnforcesAdminRoleValidationAndAuditLogging_ac02_ac18`，但方法体内仅校验了非管理员、缺失用户和 `newRule == null`，**从未**在 `M3` 单测中构造 `cancelPenaltyRate <= delayPenaltyRate` 或负数费率验证 `AC-18` 拦截至 `SettlementService` 层且原生效规则与审计日志条数不变。
  2. **`computeSettleableGrossSales` 全部 5 个拦截分支零单测**：[SettlementService.java:304-347](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L304-L347) 中的 `WAITING` 候补拦截、`CANCELED` 时 `soldCount > 0` 拦截、`CANCELED` 时未退票拦截、`FINISHED` 时 `WAITLISTING` 票拦截、`FINISHED` 时 `soldCount != activeTicketCount` 拦截，以及非管理员调用 `settleEventFunds` 越权拦截，目前均未在 `AuthAndSettlementServiceTest` 中执行。
  3. **`Corner #8` 叠加赔偿与负累计净收入往返未测**：`AuthAndSettlementServiceTest` 分别测试了“推迟后完结”与“未推迟直接取消”，尚未测试“先推迟、后彻底取消”的叠加赔偿结算，也未测试组织方初始 `totalSettledIncome = 0.00` 经取消结算变为负值（如 `-150.00`）后的持久化往返。
  4. **`viewDesensitizedStats` 与 `AuthService` 边界缺口**：
     - `viewDesensitizedStats` 未覆盖：已结算 `FINISHED` 活动（走 `settledOpt` 分支与 `RemainingStatus.SOLD_OUT`）、`CANCELED` 活动负净收入、含 `REFUNDED`/`WAITLISTING`/`WAITLIST_REFUNDED` 票被正确排除、未配置草稿 `maxCapacity == 0` 抛 `ValidationException`、`INSPECTOR` 越权、管理员查询失败时不写入 `ADMIN_QUERY_SENSITIVE` 审计日志。
     - `AuthService` 未覆盖：`ORGANIZER`/`INSPECTOR`/`ADMIN` 的 `login` 持久化往返、`USER_REGISTER` 审计日志字段核验（含零令牌/零隐私泄露）、`requireAuthenticatedUser`/`requireAuthenticatedRole` 直接反例、`hashPassword` 首尾空格保留密码及空白拒绝、`TIMEOUT` 与 `null` 实名令牌拒绝。
  5. **测试遮蔽核查结论（正向确认）**：逐条核对 [AuthAndSettlementServiceTest.java](file:///tmp/ticket-review-obz9lpuf/app/src/test/java/com/courseproj/ticketing/service/AuthAndSettlementServiceTest.java) 中全部 23 处 `assertThrows`，**未发现多因子测试遮蔽**；但在 `configureRules`（`USR-MISSING`、`null` 规则）与 `settleEventFunds`（重复结算失败、非终态结算失败）后，部分失败路径缺少对 `auditLogRepository` 条数与原对象/仓储状态未变的配套断言。
- **最小可区分回归断言建议**：
  - 按单因子原则补齐上述 `computeSettleableGrossSales` 各拦截分支、`AC-18` 非法费率、`Corner #8` 推迟+取消叠加与负累计收入往返、`viewDesensitizedStats` 结算态/取消态/失败不写审计日志，以及 `AuthService` 四角色 `login` 往返与 `USER_REGISTER` 审计断言。

---

### 发现 #5：若干低优先级代码与健壮性细节

- **优先级**：**低**
- **精确位置**：
  - [SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L217-L220)
  - [SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L284-L287)
  - [AuthService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/AuthService.java#L114-L129)、[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L91-L180)
- **证据等级**：**`源码核对`**
- **详情与建议**：
  1. `SettlementService.java:217-220`：当未配置空草稿直接撤回为 `CANCELED`（`maxCapacity == 0`）后调用 `viewDesensitizedStats`，异常信息硬编码为 `"Cannot compute statistics for unconfigured draft event "`，建议改为 `"Cannot compute statistics for event without configured capacity: "` 以避免状态文案失真。
  2. `SettlementService.java:284-287`：`queryAuditLogs` 未像 `viewDesensitizedStats`/`adminQueryEventTickets` 那样包裹在单一事务/锁作用域内（分两次加锁读取用户与日志），虽然当前用户角色不可变不致越权，但统一用只读事务/锁包裹可保证审计视图一致性。
  3. ID 前缀 `"USR-"`、`"LOG-"`、`"SET-"` 散落在业务方法字面量中，可抽为私有或 `DomainConstants` 常量以统一口径。

---

## 五、规则待确认项（需用户确认口径后再固化为 JUnit 断言）

以下 3 项均已在当前源码下核实行为，但 `requirements.md`、`corner_case.md`、`AGENTS.md` 未明示业务口径，**暂不得强行硬编码为刚性断言**：

### 待确认 #1：`FINISHED` 活动存在尚未过期的 `TicketStatus.UNUSED` 票时，`settleEventFunds` 是否允许直接结算

- **优先级**：**`规则待确认`**
- **精确位置**：[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L335-L339)、[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L404-L408)
- **证据等级**：**`规则待确认`**（现状已通过复现确认：`REPRO_4A_FINISHED_WITH_UNUSED_TICKET: settled=SET-... gross=100.00`）
- **背景与歧义**：
  - 当前 `settleEventFunds` 强制要求所有 `WAITLISTING` 票已退费（`refundUnfilledWaitlist` 已执行），但允许尚处于 `UNUSED`（尚未调用 `CheckInService.expireUncheckedTickets` 转为 `EXPIRED`）的票直接计入 `grossSales` 结算。
  - 从金额上看，缺席未验票不退钱，`UNUSED` 与 `EXPIRED` 金额一致；但从状态机闭环看，若允许未执行过期批处理前即结算，后续检票/退票状态与已结算账单的时序约束需明确。
- **待确认问题**：`settleEventFunds` 对 `FINISHED` 活动是要求先将全部 `UNUSED` 票转为 `EXPIRED` 后方可结算，还是允许 `UNUSED` 与 `EXPIRED` 同等计入票房直接结算？

### 待确认 #2：未发布即取消的活动（`DRAFT`/`PENDING_REVIEW`/`REJECTED` $\rightarrow$ `CANCELED`）是否允许生成 `EventSettlement`

- **优先级**：**`规则待确认`**
- **精确位置**：[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L296-L325)（承接 `M1.md` 待确认口径 #1）
- **证据等级**：**`规则待确认`**（现状已通过复现确认：`REPRO_4B_UNPUBLISHED_DRAFT_CANCELED_SETTLED: settled=SET-... net=0.00`）
- **背景与歧义**：
  - 当前对一个从未发布、无容量配置、无任何托管资金流水的空草稿执行 `DRAFT -> CANCELED` 后，`settleEventFunds` 会为其创建 `gross=0.00, commission=0.00, penalty=0.00, net=0.00` 的结算单并记录 `SETTLEMENT_EXECUTE` 审计日志。
- **待确认问题**：若业务确认未发布撤回不计违约金，是否应拒绝为其创建 `EventSettlement`（要求 `event.isCanceledFromPublished()`），还是保留 0 元结算单作为归档记录？

### 待确认 #3：参与者主动退票扣除的阶梯手续费（`REQ-008`）在 `settleEventFunds` 中的归属

- **优先级**：**`规则待确认`**
- **精确位置**：[SettlementService.java](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/SettlementService.java#L327-L348)（关联 `REQ-008`、`REQ-014`）
- **证据等级**：**`规则待确认`**
- **背景与歧义**：
  - 当前 `Order` / `Ticket` 模型未记录退票手续费字段，`SettlementService.computeSettleableGrossSales` 完全忽略 `TicketStatus.REFUNDED` 门票（等价于阶梯退票手续费 100% 归平台留存，不计入组织方 `grossSales`）。
  - `REQ-008` 仅说明扣除阶梯手续费并将剩余票款退还参与者，`REQ-014` 仅说明从总票款扣除佣金与赔偿后结算组织方，未明确阶梯退票手续费归属平台还是组织方分成。
- **待确认问题**：确认主动退票阶梯手续费是 100% 归平台留存（维持现状），还是计入组织方票房参与结算？

---

## 六、已核对且确认无误的范围汇总

- **密码存储与验证（[AuthService.java:216-262](file:///tmp/ticket-review-obz9lpuf/app/src/main/java/com/courseproj/ticketing/service/AuthService.java#L216-L262)）**：16 字节 `SecureRandom` 独立盐 + SHA-256 + Base64URL 无填充 + `split("\\$", -1)` + `MessageDigest.isEqual` 常量时间比对；非法/损坏哈希均安全返回 `false`，无 `NullPointerException`/`ArrayIndexOutOfBoundsException`/`IllegalArgumentException` 泄漏；Unicode 空白（含 `U+3000`）拒绝逻辑与登录校验一致。
- **零实名落库与隐私脱敏（`REQ-002` / `REQ-020`）**：`AuthService.register` 与 `SettlementService` 审计日志均不记录 `realNameAuthToken`、明文密码、真实姓名或身份证号；`OrganizerStatsDto` 仅含按日聚合与脱敏容量状态，不含任何购票人 PII。
- **费率快照隔离与 `Money` 精度（`REQ-014` / `Corner #14` / `AC-15`）**：`settleEventFunds` 与 `viewDesensitizedStats` 均严格读取 `event.getCommissionRateSnapshot()` 与 `event.calculateTriggeredPenalty()`，不受事后全局规则调价影响；`0 <= commissionRate < 1` 下 `Money.multiplyRate` 经 `HALF_UP` 舍入在数学上恒满足 `commissionAmount <= grossSales`，不会触发 `EventSettlement` 构造异常。
- **审计日志只追加不可篡改（`REQ-016` / `Corner #15`）**：`SettlementService` 无任何更新/删除审计日志入口；管理员调用 `viewDesensitizedStats` 与 `adminQueryEventTickets` 均在事务内自动记录 `ADMIN_QUERY_SENSITIVE` 日志，组织方查看自身统计不误写管理员敏感查询日志，失败请求回滚不产生脏日志。

AUDIT_COMPLETE

## 本轮补充
依据：`round-1/agy.md`（agy 初审）+ `round-1/self-review.md`（Astra 额度耗尽，coding agent 独立自审）。

| 编号 | 结论 | 处置 | 改动位置 | 回归测试（`AuthAndSettlementAuditRegressionTest`） |
| :--- | :--- | :--- | :--- | :--- |
| agy #1 PENDING 订单 / 预占未结清仍可结算（高） | 确认 | 新增 `assertNoPendingOrders`：`reservedCount>0` 或存在 `OrderStatus.PENDING` 订单时抛 `RuleViolationException` | `SettlementService.computeSettleableGrossSales` / `assertNoPendingOrders` | `reservedSeatAloneBlocksSettlement`（只有预占，没有订单）、`pendingWaitlistOrderAloneBlocksSettlementUntilClosed`（只有 PENDING 候补单，`reservedCount=0`）；关单 / 释放预占后重试结算成功 |
| agy #2 滞留 PAID 订单未对账（高） | 确认 | 新增 `reconcilePaidOrders`：每笔 PAID 订单必须对应一张有效票（UNUSED/CHECKED_IN/EXPIRED）且金额一致；PAID 订单数等于有效票数，总额等于 gross。CANCELED 场景下有效票为 0，所以不允许任何 PAID 订单 | `SettlementService.reconcilePaidOrders`、`sumActiveTicketsMatchingSoldCount`（原逻辑拆出） | `canceledEventWithUnrefundedPaidOrderBlocksSettlementUntilRefunded`、`finishedEventWithOrphanPaidOrderBlocksSettlement`；`markPaidOrderRefunded` 后重试成功 |
| agy #3 未实名账户可登录 / 鉴权（中） | 确认 | 新增 `requireRealNameVerified`，接入 `login`、`assertRole`、`requireAuthenticatedUser`（`requireAuthenticatedRole` 经由后者间接覆盖） | `AuthService` | `unverifiedAccountsAreRejectedByEveryAuthenticationEntry`：4 个入口分别断言，覆盖 Participant / Organizer，并验证已实名用户不受影响 |
| agy #4 测试盲区（中） | 部分采纳 | 补充：非管理员结算、`soldCount` 不一致、Corner #8"推迟后取消"叠加赔偿（50+150）以及负累计收入持久化往返；AC-18 补测证明 `PlatformRule` 构造器即拦截 `cancel<=delay`，非法规则无法到达 `configureRules`，生效规则与审计条数不变 | 新测试文件 | `nonAdminCannotSettleAndStateStaysUnchanged`、`soldCountMismatchAloneBlocksFinishedSettlement`、`postponedThenCanceledEventStacksPenaltiesAndPersistsNegativeIncome_corner8`、`invalidRuleCannotReachConfigureRulesAndActiveRuleStaysUnchanged_ac18` |
| 失败原子性 | 补齐 | 每个结算拒绝用例都经由 `assertSettlementRejected` 同时断言：异常类型、结算单不存在、组织方累计收入不变、审计条数不变 | 新测试文件 | 同上 |
| agy #5-1 文案 | 确认 | 改为 "event without configured capacity" | `SettlementService.viewDesensitizedStats` | — |
| agy #5-2 `queryAuditLogs` 无事务 | 确认 | 改为 `executeInTransaction` 包裹 | `SettlementService.queryAuditLogs` | 现有 `queryAuditLogs` 用例继续通过 |
| agy #5-3 ID 前缀魔法值 | 确认 | 新增 `DomainConstants.USER_ID_PREFIX/AUDIT_LOG_ID_PREFIX/SETTLEMENT_ID_PREFIX` 并替换 | `DomainConstants`、`AuthService`、`SettlementService` | — |
| agy 低：Service 依赖 `infra.db.TicketDatabase` | 不改 | 与组件图一致，属纯 Java 接口 | — | — |

## 规则待确认（未写成断言，等用户确认口径）
1. FINISHED 活动尚有 UNUSED 票（未转 EXPIRED）时能否直接结算（agy 待确认 #1）。
2. 未发布即取消的活动是否生成 0 元结算单（agy 待确认 #2）。
3. 阶梯退票手续费归平台还是计入组织方票房（agy 待确认 #3）。
4. 公开注册是否只开放 PARTICIPANT / ORGANIZER，ADMIN / INSPECTOR 是否只能预置或授权产生（自审 S-1）。

## 门禁
`./gradlew checkstyle testDebugUnitTest --offline` 本地通过（50 个测试全过，Checkstyle 0 违规）。

