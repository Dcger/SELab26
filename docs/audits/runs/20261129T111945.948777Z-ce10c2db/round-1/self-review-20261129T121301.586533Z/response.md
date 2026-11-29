# M3 第 1 轮独立自审报告（Astra 额度耗尽替代复审）

## 1. 基线与范围
- 基线 `4ad3a614be67c0b3cd048a4d203ac0188fec033b`，本地仓库 `git diff` 与 `round-1/changes.patch` 一致；变更：`DomainConstants`、`AuthService`、`SettlementService`、`AuthAndSettlementServiceTest`。
- 分层：两个 Service 零 `android.*`；依赖 `infra.db.TicketDatabase` 纯 Java 接口，与组件图 `..> DBAccess` 一致（同意 agy 低优先级备忘，不作缺陷）。

## 2. 对 agy 初审逐条复核

| agy 条目 | 自审结论 | 依据（源码核对） |
| :--- | :--- | :--- |
| #1 未拦截 PENDING 订单 / `reservedCount>0` 即结算（高） | **确认** | `SettlementService.computeSettleableGrossSales`（L303-349）只查候补队列、票状态与 `soldCount`，未读 `event.getReservedCount()`，也未查 `orderRepository().findByEventAndStatus(eventId, PENDING)`。`EventSettlement` 唯一不可覆写，过早结算不可修正。 |
| #2 未对账滞留 `PAID` 订单（高） | **确认** | Service 全程未访问 `orderRepository`；`PersistenceMutationGuards` 允许 `REFUNDED` 票 + `PAID` 订单共存，因此 CANCELED 场景下可在买家款未退时结算。FINISHED 场景应保证 `PAID` 订单集合与有效票（UNUSED/CHECKED_IN/EXPIRED）按 orderId 一一对应且金额一致。 |
| #3 登录/鉴权未校验 `realNameVerified`（中） | **确认** | `login`（L142）、`requireAuthenticatedUser`（L186）、`assertRole`（L168）均不检查该标志；`Participant`/`Organizer` 构造器接受 `false`。`Inspector`/`PlatformAdmin` 构造器固定 `true`，加守卫不影响这两类角色。 |
| #4 测试盲区（中） | **确认（部分）** | `configureRules..._ac18` 未测非法费率；`computeSettleableGrossSales` 的拦截分支与非管理员结算均未覆盖；部分失败路径缺少"仓储/审计条数不变"断言。Corner #8"推迟后取消"叠加赔偿属有价值补充。agy 关于 `viewDesensitizedStats` 结算态等其余补测建议按优先级部分采纳。 |
| #5-1 异常文案（低） | 确认 | `maxCapacity<=0` 未必是草稿（可能是已撤回的空草稿），文案可改为中性描述。 |
| #5-2 `queryAuditLogs` 不在事务内（低） | 确认 | 与其余入口不一致，改为事务包裹。 |
| #5-3 ID 前缀字面量（低） | 确认 | `"USR-"`/`"LOG-"`/`"SET-"` 违反 AGENTS §4.1-3 集中常量要求，应移入 `DomainConstants`。 |
| 待确认 #1~#3 | 同意保持 `规则待确认` | 需求未明确：FINISHED 下 UNUSED 票能否直接结算；未发布取消是否生成 0 元结算单；阶梯退票手续费归属。 |

## 3. 自审补充发现

### S-1（规则待确认）`register` 允许任意人自助注册为 `ADMIN` / `INSPECTOR`
- 位置：`AuthService.register`（L82-132）、`instantiateAccountByRole`（L264-286）。
- 证据等级：`源码核对`。只要持有有效实名令牌，就能以 `UserRole.ADMIN` 自注册并调用 `configureRules`/`settleEventFunds`，与 REQ-001 "被赋予对应角色标识" 的 RBAC 意图存在张力；检票员按需求应由组织方授权。
- 不擅自改动：`AC-01` 只写了参与者/组织方注册，但现有测试与后续 M7 预置数据都依赖 ADMIN 注册入口。需用户确认"公开注册是否只开放 PARTICIPANT/ORGANIZER，ADMIN 只由 AppContainer 预置"后再固化断言。

### S-2（低）`register` 在事务外调用外部网关后才加锁
- 位置：L93-L106。第一次查重在事务外，网关调用完成后在事务内再次查重，已防住并发重名，**不构成缺陷**。记为已核对。

## 4. 失败原子性与往返
- `settleEventFunds`：所有拦截都在 `organizer.addSettledIncome` 和保存之前抛出，事务回滚不留脏数据；新增拦截须放在同一位置之前，并补"结算单不存在、组织方收入不变、审计条数不变"的断言。
- `configureRules`：`validateRule` 在 `saveCurrentRule` 之前执行，非法费率不会写库，但现有测试未覆盖。

## 5. 测试遮蔽核对
- 现有 23 处 `assertThrows` 每处只含一个非法因子，未发现遮蔽；同意 agy 结论。

## 6. 处置建议汇总
1. 结算前拦截：`reservedCount>0`、存在 PENDING 订单、CANCELED 下存在 PAID 订单、FINISHED 下 PAID 订单与有效票不能一一对应（含金额）。
2. `requireAuthenticatedUser` 与 `login` 拒绝 `!isRealNameVerified()`；`assertRole` 同样拒绝。
3. 补齐单因子回归测试与失败后状态不变断言。
4. 修复低优先级 #5-1~#5-3。
5. 待确认项：agy 待确认 #1~#3 + 自审 S-1。

AUDIT_COMPLETE
