# M2 第 2/2 轮审计处置记录

本轮综合 `round-2/agy.md`（5 项发现 + 断言退化与剩余分支审查）与 `round-2/self-review.md`（含 R2-S1），逐项修改源码并补齐确定性单因子回归断言：

1. **发现 #1（`PENDING_REVIEW` 同态/撤回/驳回及提审转发布容量锁定旁路）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java`
   - 处置：新增 `verifyPendingReviewFrozen`，在 `prev.status == PENDING_REVIEW` 的所有更新路径上严格锁定标题、开售/举办时间、票价、精确 `maxCapacity`、实名配置、详情、三大费率快照及累计违约金，杜绝两步篡改或审核时偷扩容量。
2. **发现 #2 & #3 & R2-S1（`PUBLISHED -> CANCELED` 违约金洗白拦截、`PUBLISHED` 与终态 `FINISHED`/`CANCELED` 冻结补全）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java`
   - 处置：`PUBLISHED -> CANCELED` 强制要求 `canceledFromPublished=true`、`canceledSoldCount == prev.soldCount` 且 `accruedPenalty == prev.accruedPenalty + prev.computeSingleCancellationPenalty()`；`PUBLISHED` 冻结展示/票价/实名/详情/费率快照，且仅当 `eventDelayCount` 递增并计提不少于单次推迟赔偿时才允许 `eventTime` 后移；`FINISHED`（含 `PUBLISHED -> FINISHED`）仅允许释放 `reservedCount`；`CANCELED` 仅允许递减 `soldCount`/`reservedCount`，其余字段全面冻结。
3. **发现 #4（`MockEscrowPaymentGateway.refund` 合成默认流水号跨单冲突）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java`
   - 处置：新增 `allocateSyntheticTransactionId`，当 `"SETTLED-" + orderId` 已被其他订单占用时自动追加递增防重后缀并写入 `orderIdByTransactionId`，确保跨单流水号严格唯一。
4. **发现 #5（`Ticket` 在 `WAITLISTING -> REFUNDED` 注入伪造座位与二维码）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java`
   - 处置：当原票无座位/二维码时，仅允许在转向 `TicketStatus.UNUSED`（候补递补成功）时赋座赋码，直接退票时若携带非空凭证立即抛 `RuleViolationException`。
5. **断言退化修复与剩余分支回归覆盖**：
   - 改动位置：`EntityMapperAndIntegrityTest.java`、新增 `RepositoryRoundTwoAuditRegressionTest.java`
   - 处置：恢复 `Order` 全字段往返断言（含 `getAmount()`）并同时覆盖“有座退票”与“无座候补退票”两组 `REFUNDED` 往返及 29 位定长时间戳格式断言；在 `RepositoryRoundTwoAuditRegressionTest` 以单因子反例 + 失败后原状态保持断言完整覆盖 #1~#5、R2-S1、`Order` 逆向流转、`Participant.registeredAt` 篡改及整分/毫秒混排审计排序。
6. **待确认业务口径**：无新增待确认项；既有待确认项继续保持不硬编码断言。
