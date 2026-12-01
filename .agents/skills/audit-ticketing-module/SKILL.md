---
name: audit-ticketing-module
description: >-
  Audit changes and residual full-project defects across M1-M7 during the two-round post-development
  remediation workflow (modify -> agy + GPT Astra review remaining issues -> modify, with coding-agent
  self-review fallback on Astra quota exhaustion). Verifies commit baselines, prior findings, public
  entry points, failure atomicity, UI/backend parity, persistence round-trips, and JUnit assertions.
---

# Ticketing Remediation Audit Skill (`audit-ticketing-module`)

`M1` ~ `M7` 全部模块已开发完毕，不再新增功能模块。当前工作流为**“精简修改 $\rightarrow$ 两个 Agent 审核仍存在的问题 $\rightarrow$ 再精简修改”的两轮闭环**（`agy` 初审、`GPT-6.2 Astra` 复审，以及 Astra 额度耗尽时当前 coding agent 的独立替代复审）。审计时严格按以下六个动作核查本次改动与全仓残余缺陷；技术栈、分层依赖、Checkstyle 门禁与业务红线统一引用根目录 [`AGENTS.md`](../../../AGENTS.md)，不重复维护第二份规范。

---

## 审计执行六步法

### 1. 记录提交基线、变更范围与代码精简性
- 记录基线提交 SHA、当前代码快照及 `evidence/changes.patch`（本地自审核对 `git diff <base>`）。
- 对照 [`AGENTS.md`](../../../AGENTS.md) 检查是否存在跨层逆向依赖、`android.*` 侵入纯 Java 层、魔法值、冗余包装或代码膨胀（严守 Checkstyle 单文件 `<= 600` 行、单方法 `<= 80` 行等精简约束）。

### 2. 对照历史报告复验并深挖全仓仍存留的问题
- 读取 `docs/audits/` 历史报告，以及 `evidence/previous-*`（第 2 轮）或同轮前序 `evidence/agy.md`（复审/自审阶段），逐条确认旧问题是否**彻底修复**、**引入衍生回归**或属**误报**。
- 同步排查 `M1` ~ `M7` 仍存留的逻辑与交互缺陷，重点核查：**前后端与多阶段校验一致性**（草稿保存/重改/提审/发布口径统一）、**表单无损回显与可用性**（防时间截断漂移、防空值被默认值覆盖、输入框具备持久可见字段标签）、**业务时钟推进与到期批处理自动同步**、**退票明细与审计日志金额明示**。

### 3. 穷举同一业务不变式的全部公开入口
- 针对每条状态守卫、费率快照锁定、终态防篡改、隐私/余票脱敏规则，列出目标实体与 DTO 的**所有公开入口**：
  - 全部 `public` 构造器、`Builder`、静态工厂方法；
  - 状态跃迁方法（如检查是否存在 `transitStatus` 绕过 `submitForReview` 锁费率的旁路）；
  - 持久化还原入口（`rehydrate` / `*Snapshot` / `PersistedState`）。
- 凡主入口设防而旁路入口可绕过不变式的，一律作为逻辑缺陷报告。

### 4. 验证失败后的对象状态（失败原子性）与持久化往返
- **失败原子性（Failure Atomicity）**：检查多字段变更方法、集合/映射写入及计数器递增（含 `Integer.MAX_VALUE` 加法溢出、`split(..., -1)`、Unicode 空白 `U+3000` 等边界）。确认任何校验失败或溢出抛异常（须为 `TicketingException` 子类，严禁泄漏裸 `ArithmeticException`/`NullPointerException`/`IndexOutOfBoundsException`）之后，**原对象的所有字段值与状态保持调用前原样，零半截写入**。
- **持久化模型往返恢复**：核查所有合法业务状态（包含新建未配置草稿、未发布撤回、跨越活动完结时刻待超时关单等边界合法态）经 `toSnapshot()` / `toPersistedState()` $\rightarrow$ `rehydrate(...)` 能否无损往返恢复，同时确认跨状态非法脏计数被拦截。

### 5. 对比新旧测试实际执行的断言与测试遮蔽
- **防断言退化**：对照 `changes.patch` 检查重构或拆分测试时，是否意外删除了原先覆盖独立业务入口（如售票时间窗、检票授权前后变化、候补递补后禁再退费）的断言。
- **防测试遮蔽（Test Masking）**：检查每个反例测试是否遵守**“单因子反例原则（每次只引入一个非法条件）”**。若同一构造器/调用同时传入两处非法参数（如人数超容 + 负数按日销量），前序检查提前抛异常会导致后序目标分支从未执行，必须指出遮蔽位置。
- **状态保持断言**：检查失败路径测试是否在 `assertThrows` 之后同时断言了原对象的状态与关键字段未被污染。
- **业务待确认项克制原则**：对需求文档尚未敲定的纯业务策略问题（如“未发布草稿撤回是否计收违约赔偿”、“0.01 元极端微额票池分位舍入规则”），在用户确认口径前不得强行要求硬编码为业务断言。

### 6. 按三类证据等级规范输出报告
每条发现必须给出：**优先级（高 / 中 / 低 / 规则待确认）**、**精确文件与行号**、**证据等级**、**触发输入条件**、**实际结果 vs 预期结果**、**最小可区分回归断言建议**。证据等级严格区分以下三类：
- **`已复现`**：在当前审计目录实际执行了 `./gradlew` 测试或编译运行了最小 Java 复现代码并观察到故障输出（严禁将静态推演标为“已复现”或“实测”）；
- **`源码核对`**：基于精确源码路径、控制流与数据流核实确认的缺陷、异味或测试盲区；
- **`规则待确认`**：`requirements.md`、`corner_case.md`、`AGENTS.md` 存在留白或歧义，需交由用户在后续批次确认业务口径后再固化为 JUnit 断言。

若本轮复核未发现新增缺陷，亦须明确列出已核对的文件、入口、往返路径与测试集。通过 `scripts/audit_cycle.py` 调用（含 `self-review`）时，报告非空且最后一行单独输出 `AUDIT_COMPLETE`。
