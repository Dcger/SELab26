# M2 第 1/2 轮审计处置记录

本轮综合 `round-1/agy.md`（10 项发现 + 测试盲区）与 `round-1/self-review.md`（S-1 ~ S-3），逐项修改源码并补充单因子确定性 JUnit 回归断言：

1. **发现 #1 & #4（`MockEscrowPaymentGateway` 余额虚增、关闭会话重开令牌与跨单交易号重放）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/gateway/MockEscrowPaymentGateway.java`
   - 处置：`CLOSED` 会话仅允许 `refundAmount.equals(orderAmount)` 的 100% 延迟回调全额退还（托管余额净增 `0.00`）；`CREATED` 未入账会话禁止 `0.00` 退款；`createEscrowPayment` 仅在 `existing.status == CREATED` 且同参时幂等返回；新增 `orderIdByTransactionId` 拦截跨订单 `transactionId` 重放。
2. **发现 #2 & #3 & #9（关联已付款订单/模式校验、持久化更新前向状态机单调性及凭证/价格/容量/推迟次数不可篡改）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceMutationGuards.java`、`PersistenceIntegrityValidator.java`
   - 处置：新增 `PersistenceMutationGuards`，对 `Ticket` 强制关联已付款（退票态含已退款）订单且禁止 `BUY` 订单生成候补票态，锁定已签发 `seatNumber`/`qrCode` 及前向状态流转；对 `WaitlistEntry` 强制已付款订单与 `WAITING -> 终态` 单向流转；对 `Order` 锁定已写入 `transactionId` 与前向状态转换；对 `Event` 锁定提审发布后 `price`、费率快照、`maxCapacity` 不缩减及 `delayCount`/违约金不回退；对 `UserAccount` 禁止 `Organizer.delayCount` 减少、`Participant.registeredAt` 篡改与 `realNameVerified` 降级。
3. **发现 #5 & S-2（评论作者角色与评论/结算活动终态前置校验）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/infra/db/PersistenceIntegrityValidator.java`
   - 处置：`validateCommentInsert` 强制校验作者为 `PARTICIPANT` 且活动已 `FINISHED`；`validateSettlementInsert` 强制校验活动已 `FINISHED` 或 `CANCELED`。
4. **发现 #6（`InMemoryTicketDatabase` 嵌套事务吞异常回滚语义与 $O(N^2)$ 快照拷贝）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/infra/db/InMemoryTicketDatabase.java`
   - 处置：改为 `txDepth` + `txRollbackOnly` 顶层单次快照机制，内层事务异常即使被外层吞掉亦强制触发整笔回滚并抛 `RuleViolationException`，消除嵌套重复拷贝并与 Room SQLite 事务语义对齐。
5. **发现 #7 & S-1（跨角色脏列检测与定长纳秒时间戳格式化）**：
   - 改动位置：`app/src/main/java/com/courseproj/ticketing/infra/db/EntityMappers.java`
   - 处置：`toDomain(UserEntity)` 增加 `verifyCleanRoleProfileColumns` 拒绝四类角色的跨角色污染列；统一使用 `uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS` 输出 29 位定长时间戳，确保 SQLite `ORDER BY` 字典序与时序一致。
6. **发现 #8 & #10（`EventDao` 空时间排序对齐、实名网关域名大小写归一化、`orders.transaction_id` 跨单唯一性）**：
   - 改动位置：`EventDao.java`、`MockThirdPartyAuthGateway.java`、`OrderEntity.java`、`OrderDao.java`、`DaoCoreRepositories.java`
   - 处置：`EventDao.findByStatus` 使用 `CASE WHEN event_time IS NULL THEN 1 ELSE 0 END` 与 `nullsLast` 对齐；`MockThirdPartyAuthGateway` 将 scheme/host 归一化为小写；`OrderEntity` 增加 `transaction_id` 唯一索引并在 `OrderDao`/`DaoOrderRepository` 拦截跨单复用。
7. **测试盲区与 S-3 回归覆盖**：
   - 改动位置：`RepositoryAndGatewayTest.java`、`EntityMapperAndIntegrityTest.java`、新增 `RepositoryRoundOneAuditRegressionTest.java`
   - 处置：补齐逐字段非主键断言、全边界状态往返（含未配置草稿/取消、发布后取消、完结残留预占、带座退票、4 种候补态、长度前缀整数溢出）、跨角色脏列单因子反例、嵌套事务回滚、`executeInTransaction`、`RoomTicketDatabase.from(null)` 及全部失败后原状态未变断言。
8. **待确认业务口径**：M1 遗留的两项业务待确认口径保持不硬编码断言。
