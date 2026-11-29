# M2 存储与网关模块独立替代复审报告（第 2/2 轮 · Coding Agent Self-Review）

因 `gpt-6.2-astra` CLI 本轮仍处于配额上限跳过状态，当前 coding agent 严格遵循 `.agents/skills/audit-ticketing-module/SKILL.md` 六步法与 `AGENTS.md`，对照上一轮 `previous-*` 档案及本轮 `round-2/agy.md` 对 13 个变更文件及全部 M2 存储与网关代码执行独立复审。

---

## 一、对第 1 轮修复与本轮 `round-2/agy.md` 结论的逐条复核

1. **上轮已闭环项复验（`源码核对` + `已复现`）**：
   - `agy #1/#2/#5/#6/#7/#8/#9/#10` 与 `self-review S-1/S-2/S-3` 均已在源码与 34 例通过的 JUnit 测试中验证闭环；`TicketingRoomDatabase` 编译产物已确认生成 `orders(transaction_id)` 唯一索引且全库零实名隐私字段。
2. **本轮 `agy.md` 5 项新/残余发现复核结论**：
   - **#1（高，`PENDING_REVIEW` 同态/撤回/驳回及提审转发布容量锁定旁路）**：**完全确认（`源码核对`）**。`PENDING_REVIEW` 状态下除允许合法状态流转至 `{PUBLISHED, REJECTED, CANCELED}` 外，其 `title`、`eventTime`、`saleStartTime`、`price`、`maxCapacity`（严格相等，不可在审核动作中偷改容量）、`requireRealName`、`thirdPartyAuthApi`、`detail` 及三大费率快照均须严格冻结，仅在已落库为 `REJECTED` 后才允许组织方重新编辑。
   - **#2（高，`PUBLISHED -> CANCELED` 伪造 `canceledFromPublished=false` 逃避取消违约金）**：**完全确认并补充跨层时序兼容性（`源码核对`）**。当 `prev.status == PUBLISHED && next.status == CANCELED` 时，必须强制 `next.isCanceledFromPublished() == true`、`next.getCanceledSoldCount() == prev.getSoldCount()`、`next.calculateTriggeredPenalty().equals(prev.calculateTriggeredPenalty().add(prev.computeSingleCancellationPenalty()))`，同时允许 `next.getSoldCount() <= prev.getSoldCount()` 与 `next.getReservedCount() <= prev.getReservedCount()`（兼容 M4 `cancelEvent` 在同一内存聚合上完成 `transitStatus(CANCELED)` + `releaseOneSoldSeat`/`releaseOneReservedSeat` 后一次性 `save` 的标准工作流）。
   - **#3（中，`PUBLISHED`/`FINISHED`/`CANCELED` 终态核心字段冻结补全）**：**完全确认（`源码核对`）**。`PUBLISHED` 冻结标题、开售时间、实名配置、详情、票价与费率快照，且仅当 `eventDelayCount` 递增并计提不少于单次推迟违约金时才允许 `eventTime` 后移（时间未变时推迟次数与违约金亦不得凭空变动）；`FINISHED` 仅允许 `reservedCount` 单调不增（超时清扫），其余全部字段严格冻结；`CANCELED` 仅允许 `soldCount` 与 `reservedCount` 单调不增（退票清退），其余全部字段（含 `canceledSoldCount`、`canceledFromPublished`、`accruedPenalty`）严格冻结。
   - **#4（中，`MockEscrowPaymentGateway.refund` 合成 `"SETTLED-" + orderId` 流水号冲突）**：**完全确认（`源码核对`）**。改为调用 `allocateSyntheticTransactionId(cleanOrderId)`，若 `"SETTLED-" + cleanOrderId` 已被其他订单占用则递增后缀直至全局唯一并登记入 `orderIdByTransactionId`。
   - **#5（低，`Ticket` 在 `WAITLISTING -> REFUNDED` 注入伪造座位与二维码）**：**完全确认（`源码核对`）**。当 `prev.getSeatNumber() == null` 时，仅 `next.getStatus() == TicketStatus.UNUSED`（候补递补出票）允许写入非空座位与二维码，其余流转必须保持 `null`。
3. **测试断言退化与前瞻防遮蔽复核（`源码核对`）**：
   - 确认 `EntityMapperAndIntegrityTest` 需同时恢复 `Order` 全字段断言（含 `getAmount()`、`getMode()`、`getExpiresAt()`、`getUserId()`、`getEventId()`）并同时保留“有座退票 `REFUNDED`”与“无座候补退票 `REFUNDED`”两组独立往返测试；
   - 确认 `RepositoryRoundOneAuditRegressionTest` 中 `tamperedPrice` 须基于原已落库 `Event` 的详情与时间仅单因子修改 `price`，避免加入 `detail` 锁定后演变为多因子遮蔽。

---

## 二、独立补充核查

- **补充核查 R2-S1（`PUBLISHED -> FINISHED` 跃迁时的字段一致性，`源码核对`）**：当 `prev.status == PUBLISHED && next.status == FINISHED` 时，除状态变更为 `FINISHED` 及允许 `reservedCount <= prev.reservedCount` 外，`eventTime`、`maxCapacity`、`soldCount`、`eventDelayCount`、`accruedPenalty` 等均不得在完结跃迁瞬间被顺带篡改。将在 `PersistenceMutationGuards` 一并收口校验。
- **待确认口径核对**：无新增业务待确认项；既有待确认项继续保持不硬编码断言。

AUDIT_COMPLETE
