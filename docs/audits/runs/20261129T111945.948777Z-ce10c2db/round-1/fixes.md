# M3 第 1 轮处置记录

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
