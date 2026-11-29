审计范围：M3 认证、规则治理与资金结算模块（AuthService、SettlementService 及单测）。基线 4ad3a614be67c0b3cd048a4d203ac0188fec033b。第 1/2 轮。
你是本轮只读审计者。请先阅读 `.agents/skills/audit-ticketing-module/SKILL.md` 与根目录 `AGENTS.md`，严格执行审计六步法：
1. 记录提交基线并核对 `evidence/changes.patch`；
2. 对照 `docs/audits/` 对应模块旧报告及 `evidence/` 内前序报告逐条复验；
3. 穷举同一业务不变式的所有公开入口（构造器、工厂、状态流转、rehydrate）；
4. 验证失败后的对象状态原子性（异常 + 原字段未变）及合法状态持久化往返恢复；
5. 对比新旧测试实际执行的断言，排查测试遮蔽（每个反例仅引入一个非法条件）与断言退化；
6. 严格区分 `已复现`、`源码核对`、`规则待确认` 三类证据（静态推演严禁标为已复现/实测；未敲定的业务口径标为规则待确认）。
看不到源码须明确报错。以中文 Markdown 输出；无新增问题也须列出已核对范围。
你只负责返回报告，父 coding agent 负责修改、执行门禁和推进工作流。不要递归调用 `scripts/audit_cycle.py`。
完成有效审计后最后一行单独写 AUDIT_COMPLETE。
阅读 evidence/agy.md，逐条确认、更正或驳回 Gemini 结论，再独立排查遗漏。