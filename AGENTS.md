# AGENTS.md — 活动票务与报名系统开发规范与协作指南

本文档是本仓库（**单机全功能 Android App + 精简 UI** 方案）的最高工程准则。所有开发者与大模型智能体（Agent）在生成存根契约、实现业务代码、编写单元测试、执行模拟用户压测、检查代码风格与重构代码异味时，必须无条件遵守本文档约定。

---

## 1. 技术栈、版本与外部库白名单

### 1.1 基础环境与工具链版本
- **操作系统**：Linux (`x86_64`)
- **编程语言**：Java 17（OpenJDK `17.0.21.1`，严禁混用 Kotlin；编译目标基于 Android SDK 35 `android.jar`，可使用 `var`、`record`、`switch` 表达式、`java.time.*`、`BigDecimal`、`java.util.concurrent.*`，禁止调用 `android.jar` 未收录的桌面专属 API 如 `Runtime.version()`）
- **构建工具**：Gradle `8.11.1`（统一使用仓库根目录 `./gradlew` 执行）
- **Android 构建插件 (AGP)**：`com.android.application` `8.9.2`
- **Android SDK 版本**：
  - SDK 路径：`/home/dcger/Android/Sdk`（由 `local.properties` 配置，不入库）
  - `compileSdk = 35`，`targetSdk = 35`，`minSdk = 26`（原生支持 `java.time.*`）
  - 预置模拟器 AVD：`ticket_api35`（Android 15 / API 35 `x86_64`）
- **代码风格与异味检测器**：Checkstyle `10.20.1`（Google Java Style + 反代码异味规则，配置文件：`config/checkstyle/checkstyle.xml`）

### 1.2 允许使用的外部库白名单
除 JDK 17 标准库与 Android SDK 自带 API 外，**仅允许使用以下已在 `app/build.gradle` 中声明的依赖**（未经允许禁止引入其他第三方库）：

| 类别 | Maven 坐标 | 用途说明 |
| :--- | :--- | :--- |
| 精简 UI | `androidx.appcompat:appcompat:1.7.0` | 基础兼容 `Activity` / `Dialog` |
| 精简 UI | `com.google.android.material:material:1.12.0` | 简洁按钮、输入框、标签页与卡片控件 |
| 精简 UI | `androidx.recyclerview:recyclerview:1.3.2` | 活动列表、门票列表、评论与审计日志列表 |
| 精简 UI | `androidx.constraintlayout:constraintlayout:2.2.0` | 基础页面布局 |
| 本地持久化 | `androidx.room:room-runtime:2.6.1` + `room-compiler:2.6.1` | 单机 SQLite 事务存储与四大核心数据部分关联持久化 |
| 电子票码 | `com.google.zxing:core:3.5.3` | 纯 Java 生成门票唯一核验二维码矩阵 (`REQ-005`/`REQ-012`) |
| JVM 单元测试 | `junit:junit:4.13.2` | 业务单测、多线程并发抢票零超卖测试、LLM 模拟用户测试 |
| 设备测试 | `androidx.test.ext:junit:1.2.1`, `espresso-core:3.6.1` | 可选 Android 仪器化集成测试 |

---

## 2. 项目目录结构与分层约定

```text
.
├── AGENTS.md                        # AI 与开发者工程规范手册（本文档）
├── requirements.md                  # 需求规格说明（REQ-001 ~ REQ-021）
├── UseCase.md                       # 四类角色核心功能说明
├── corner_case.md                   # 核心业务边界与极端竞态测试场景集（单测与模拟用户压测依据）
├── docs/
│   └── acceptance-plan.md           # 人工实测验收清单（正常流、边界值、非法输入、状态流转逐条打勾）
├── UML/                             # 系统设计图（类图、构件图、用例图、时序图 .puml & .png）
├── config/checkstyle/checkstyle.xml # Google Java Style + 代码异味与反占位检测规则
├── scripts/count_loc.py             # 手写有效 Java 代码行数统计脚本（排除 XML 与生成代码）
└── app/
    ├── build.gradle                 # Android 应用、Checkstyle 与测试配置
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/                 # 精简 XML 布局与字符串资源（不计入 1500 行代码量）
        │   └── java/com/courseproj/ticketing/
        │       ├── TicketingApplication.java
        │       ├── model/           # 领域实体、Money 值对象、集中常量(DomainConstants)与枚举
        │       ├── dto/             # 请求参数封装与脱敏响应 DTO（防余票数字/实名隐私泄露）
        │       ├── exception/       # 业务异常体系（认证、越权、校验、状态流转、规则拦截）
        │       ├── repository/      # 纯 Java 仓储接口与原子事务执行器接口（隔离存储细节）
        │       ├── gateway/         # 外部实名认证与平台托管支付网关接口及单机模拟实现
        │       ├── service/         # 核心业务服务层（纯 Java，严格对应 UML 7 大 Service）
        │       ├── infra/db/        # Room SQLite 数据库、DAO 及 Repository 持久化实现
        │       ├── di/              # 单机依赖装配容器与预置演示环境初始化（AppContainer）
        │       └── ui/              # 精简 Android 界面层（薄视图，严禁写业务规则）
        │           ├── auth/        # 登录、注册（公安实名模拟）与角色入口
        │           ├── client/      # 活动参与者与活动组织方界面模块（ClientUI）
        │           ├── scanner/     # 现场检票员扫码/输码单次核验界面模块（ScannerUI）
        │           ├── admin/       # 平台管理员规则配置、活动审核、资金结算与审计界面（AdminConsoleUI）
        │           └── common/      # 二维码 Bitmap 渲染工具与通用列表组件
        └── test/java/com/courseproj/ticketing/
            ├── SmokeTest.java       # 测试框架冒烟基准测试
            ├── model/               # M1 领域模型、状态机与金额精度单测
            ├── infra/               # M2 存储仓储与外部模拟网关单测
            ├── service/             # M3 ~ M6 各核心业务服务模块单测与高并发零超卖压测
            └── simulation/          # M7 前置：基于 corner_case.md (1~16) 的多角色模拟用户压测
```

### 分层依赖铁律
1. **依赖单向流动**：`ui` $\rightarrow$ `di` $\rightarrow$ `service` $\rightarrow$ `{model, dto, exception, repository(接口), gateway(接口)}`；`infra/db` 实现 `repository` 接口。
2. **纯 Java 业务核心隔离**：`model/`、`dto/`、`exception/`、`repository/`、`gateway/`、`service/` **必须是 100% 纯 Java 17 代码，严禁出现任何 `import android.*`**。这保证了全部业务逻辑、高并发压测与模拟用户多轮测试无需启动模拟器即可通过 JUnit 毫秒级运行。
3. **与 UML 严格对齐**：包结构、核心类名与方法签名契约须与 `UML/class_diagram.puml`、`UML/component_diagram.puml` 和 `UML/sequence_diagram.puml` 保持一致。

---

## 3. 构建、运行、单测与 Linter 精确命令

所有命令均在仓库根目录 `/home/dcger/CourseProj/软件工程/01` 下执行：

### 3.1 代码风格与静态检查（Linter）
```bash
# 运行 Checkstyle（Google Java Style + 反异味 + 禁 TODO/FIXME，0 警告 0 错误方可通过）
./gradlew checkstyle

# 运行 Android Lint 静态缺陷扫描
./gradlew lintDebug
```

### 3.2 单元测试与全量门禁
```bash
# 运行全部 JVM 单元测试（含模块单测、并发抢票压测、模拟用户交互压测）
./gradlew testDebugUnitTest

# 运行单个测试类
./gradlew testDebugUnitTest --tests "com.courseproj.ticketing.SmokeTest"

# 一键执行全量质量门禁（testDebugUnitTest + checkstyle + lintDebug）
./gradlew check
```

### 3.3 构建 APK 与有效代码量统计
```bash
# 编译生成 Debug APK（输出至 app/build/outputs/apk/debug/app-debug.apk）
./gradlew assembleDebug

# 统计手写有效 Java 代码行数（自动排除 XML、Gradle 与 build/generated 生成代码）
./gradlew countLoc
```

### 3.4 模拟器启动与安装运行
```bash
# 后台启动预置 Android 15 模拟器（人工实测验收界面时使用）
~/Android/Sdk/emulator/emulator -avd ticket_api35 &

# 等待设备就绪后安装并启动应用
adb wait-for-device
./gradlew installDebug
adb shell am start -n com.courseproj.ticketing/.ui.auth.MainActivity
```

---

## 4. 硬性编码规范、质量门禁与禁止项

### 4.1 四大工程红线（严禁触碰）
1. **禁止占位与敷衍**：
   - 严禁在代码中出现任何 `TODO`、`FIXME` 注释（由 Checkstyle `TodoComment` 规则强制拦截）。
   - 在正式功能实现阶段，严禁出现空方法体敷衍、硬编码假返回值（如直接 `return true;` 或返回写死的假列表）或残留未实现的 `UnsupportedOperationException`。（注：仅在“契约存根生成阶段”允许非抽象契约方法临时使用 `throw new UnsupportedOperationException("Contract stub");` 以通过 `javac` 返回值检查，进入模块实现后必须 100% 替换为真实逻辑）。
2. **禁止绕过检查**：
   - 严禁随意添加 `@SuppressWarnings`、`@SuppressLint` 或 `// CHECKSTYLE:OFF` 来屏蔽编译器或静态检查警告；若极个别场景因第三方框架泛型擦除确实无法消除，必须在注解上方紧邻单行注释写明具体技术原因。
3. **禁止滥用弱类型与魔法值**：
   - 严禁使用泛型裸类型（Raw Types，如裸 `List`、`Map`、`Class`），必须声明完整泛型参数；严禁滥用 `Object` 或散乱 `Map<String, Object>` 传递业务对象。
   - 严禁在业务代码中裸写魔法数字或魔法字符串（如 `0.3`、`48`、`"PUBLISHED"`）；所有阈值、时限、默认配置必须集中定义在 `DomainConstants` 中，状态、角色、模式、审计动作必须使用强类型 `enum`。
4. **禁止静默吞异常**：
   - 严禁空 `catch` 块，严禁捕获异常后既不向上抛出明确业务异常也不记录错误上下文；所有异常必须转化为语义清晰的 `TicketingException` 子类或执行显式回滚与错误反馈。

### 4.2 代码风格与消除代码异味硬指标（由 `./gradlew checkstyle` 强制拦截）
1. **排版与导入**：统一 **2 个空格缩进**，严禁 Tab；UTF-8 编码；单行最大长度 **100 字符**；K&R 大括号风格，所有 `if`/`else`/`for`/`while` 必须加 `{}`；**严禁通配符导入**（`import xxx.*;`）与未使用导入。
2. **反代码异味限制**：
   - 单文件总行数 `<= 600` 行（防止上帝类 `God Class`）；
   - 单方法非空行数 `<= 80` 行（超长流程须拆分为职责单一的私有方法）；
   - 方法参数个数 `<= 8` 个（多参数输入须封装为 `dto/*Command` 或 `*Criteria`）；
   - 单方法圈复杂度（`CyclomaticComplexity`）`<= 15`；
   - 严禁使用 `==` 比较字符串；`switch` 语句必须包含 `default` 分支；重写 `equals` 必须同时重写 `hashCode`。

### 4.3 业务安全与实验核心红线
1. **有效代码量红线**：`app/src/main/java` 下手写有效 Java 代码必须 **大于 1500 行**；XML 布局与自动生成代码不计入，严禁通过无意义废代码凑行数。
2. **金额精度红线**：所有票价、佣金、阶梯手续费、推迟/取消赔偿金运算必须统一通过封装 `BigDecimal`（保留两位小数 `RoundingMode.HALF_UP`）的 `Money` 值对象完成，**严禁使用 `float` 或 `double` 运算金额**。
3. **隐私最小化与余票脱敏红线（`REQ-002`、`REQ-004`、`REQ-020`）**：
   - 本地数据库全部表、内存实体及审计日志中**绝对禁止存储用户真实姓名与身份证号**；
   - 普通参与者活动视图 DTO **绝对禁止包含精确剩余票数字段**，仅允许返回 `RemainingStatus`（`>30%` 为 `AMPLE`，`<=30%` 为 `TIGHT`，`0` 为 `SOLD_OUT`）；
   - 面向组织方与检票员的接口**绝对禁止返回购票人真实姓名或完整手机号**。
4. **并发一致性、状态机与权限不可篡改红线（`REQ-001`、`REQ-006`、`REQ-013`、`REQ-016`、`REQ-017`）**：
   - 下单预占、支付出票、超时关单（含延迟支付自动退款竞态）、退票递补、双闸机并发单次核验必须在原子锁及事务内完成，确保 **0 超卖、0 少卖、票 ID 与座位唯一、二维码仅单次有效**；
   - 严禁逆向非法状态流转；严禁提供组织方修改已发布票价、缩容低于已售数、删差评、冒充官方发评、资金入管理员私户、或任何角色篡改/删除 `AuditLog` 的接口。

---

## 5. 模块划分、依赖方向与开发验收顺序

### 5.1 模块边界与验收映射表
全项目按职责与拓扑依赖划分为 **7 个无环模块（`M1` ~ `M7`）**，严禁跨层逆向依赖：

| 模块 | 包含目录 / 核心类 | 核心职责 | 允许依赖 | 同步必补单测文件 | 对应 `acceptance-plan.md` 验收项 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`M1` 领域模型** | `model/*`, `dto/*`, `exception/*` | `Money` 精度运算、状态枚举与状态机、余票 30% 分界、脱敏 DTO、业务异常 | 仅 JDK 17 | `model/DomainModelTest.java` | `AC-13`, `AC-15`, `AC-18`（规则/精度底座） |
| **`M2` 存储与网关** | `repository/*`, `infra/db/*`, `gateway/*` | Room SQLite 四大核心表与治理表事务存储、只追加审计仓储、实名与公户托管支付模拟网关 | `M1` | `infra/RepositoryAndGatewayTest.java` | `AC-01`, `AC-06`, `AC-12`（零实名落库/公户托管/防删改底座） |
| **`M3` 认证与结算** | `service/AuthService`, `service/SettlementService` | 公安实名注册、登录与 RBAC 鉴权；全局费率配置、场次资金结算、脱敏按日统计、敏感查询留痕与审计检索 | `M1`, `M2` | `service/AuthAndSettlementServiceTest.java` | `AC-01`, `AC-02`, `AC-11`, `AC-12`, `AC-15`, `AC-18` |
| **`M4` 活动与候补** | `service/WaitlistService`, `service/EventService` | 候补 FIFO 入队/自动递补/截止退费；活动草稿、提审固化快照、审核发布/驳回、脱敏搜索、推迟、取消全退、免费扩容、授权检票员 | `M1`, `M2`, `M3` | `service/EventAndWaitlistServiceTest.java` | `AC-03`, `AC-04`, `AC-05`, `AC-08`, `AC-13`, `AC-17`, `AC-20`, `AC-22`, `AC-24` |
| **`M5` 订单与退票** | `service/TicketOrderService` | 同意书与活动实名拦截、原子预占/候补建单、防重幂等、支付出票、超时关单与延迟回调自动单次退款、48h 阶梯退票与推迟免责全退、高并发零超卖 | `M1`~`M4` | `service/TicketOrderAndConcurrencyTest.java` | `AC-06`, `AC-07`, `AC-14`, `AC-16`, `AC-19`, `AC-23` |
| **`M6` 核验与评论** | `service/CheckInService`, `service/CommentService` | 检票授权校验、双闸机并发原子单次扫码（零隐私返回、防跨场误伤）、缺席转 `EXPIRED`；完结持票发评、防抢评/空评/删评 | `M1`~`M3` | `service/CheckInAndCommentServiceTest.java` | `AC-09`, `AC-10`, `AC-21`, `AC-25`, `AC-26` |
| **`M7` 装配与界面** | `di/AppContainer`, `TicketingApplication`, `ui/**`, `res/**` | 单机容器与预置演示数据装配、ZXing 二维码渲染、登录/参与者与组织方/检票终端/管理后台四角色薄视图 | `M1`~`M6` | 模拟压测 `simulation/CornerCaseSimulationTest.java` + 模拟器实测 | 全表端到端人工验收 `AC-01` ~ `AC-26` |

### 5.2 模块依赖方向与开发推进顺序
- **单向依赖 DAG**：`M1` $\leftarrow$ `M2` $\leftarrow$ `M3` $\leftarrow$ `{M4, M6}`，`M4` $\leftarrow$ `M5`，`{M1..M6}` $\leftarrow$ `M7`。
- **严格开发顺序**：`契约存根（已完成）` $\rightarrow$ **`M1` $\rightarrow$ `M2` $\rightarrow$ `M3` $\rightarrow$ `M4` $\rightarrow$ `M5` $\rightarrow$ `M6`** $\rightarrow$ `corner_case.md (1~16) 多轮模拟用户压测` $\rightarrow$ **`M7`** $\rightarrow$ `docs/acceptance-plan.md 人工打勾验收`。
- **过站门禁**：每完成一个模块（`M1`~`M7`），必须同步补全上表对应单测并执行 `./gradlew checkstyle testDebugUnitTest` 全部通过后，方可进入下一模块。

### 5.3 每批实现后的两轮审计

当前 coding agent 每完成一批可测试的功能或修复，在继续下一批授权开发前运行仓库脚本。一次完整的审计修复循环算同一批。两轮各按 **agy（Gemini 4 Neon High）审计 → GPT-6.2 Astra High 阅读该报告并独立复核 → 当前 coding agent 修改和验证** 的顺序执行。只读审计者交回报告即可。

1. 记录本批开发前的提交。实现完成后运行 `python3 scripts/audit_cycle.py start "模块及本批目标" --base <开发前提交>`，保存标准输出的运行编号。已有未完运行直接沿用该编号。
2. 运行 `python3 scripts/audit_cycle.py review <运行编号>`。脚本按顺序调用两位审计者。阅读输出目录里的 `agy.md` 和 `astra.md`，逐项复核。对确认的问题修改源码并补有区分度的回归断言；对误报记录反证，对需求歧义记录待确认口径。
3. 将本轮每项发现、处置理由、改动位置、测试及剩余问题写入临时 Markdown 文件，运行 `python3 scripts/audit_cycle.py fix <运行编号> --files <本轮修复的文件路径...> < 处置文件`。脚本记录修复差异并重新运行 Checkstyle 与 JVM 单测。门禁失败时修复并重试本步骤；有实际阻塞时保留正在处理的阶段。
4. 第一次 fix 成功后立即重复步骤 2、3。第二轮两位审计者都能读取上一轮报告、处置、门禁日志及修复后的代码。第二次 fix 成功后继续下一项已授权任务。例行审计、修复和继续开发由当前 agent 在同一任务内推进。
5. 每批证据保存在 `docs/audits/runs/<运行编号>/`。用 `status <运行编号>` 查询阶段。`events.jsonl` 记录时间、模型、尝试与结果；每轮保留输入快照、差异、提示词、原始回复、失败日志、修复说明及门禁输出。中断后重新执行当前阶段；已成功的审计报告沿用原快照。审计报告按实际验证情况区分“已复现”“源码核对”“规则待确认”。

6. 每次审计、额度跳过和修复都由脚本在当前分支单独提交到本地 Git。fix 只选择本轮负责的完整文件；同一文件混有其他人的改动时先分离批次。无须修改代码时使用 `--no-change` 取代 `--files`，仍提交处置依据。使用 `git log --all --fixed-strings --grep=<运行编号>` 查询该批历史。
7. agy 和 Codex 均以非交互全权限运行，起始目录为审计快照的临时副本。默认每次调用最多等待 1800 秒（可设 `AUDIT_TIMEOUT_SECONDS`）。仅在 Astra 的 CLI 明确返回额度耗尽时记录跳过并继续；认证、网络、普通限流及其他错误留下失败提交，排除故障后重试。

---

## 6. 编码防坑铁律（M1 审计经验沉淀）

后续 `M2` ~ `M7` 开发与自审必须逐条对照以下从 `M1` 审计中提炼的实战教训：

1. **校验收口与反参数膨胀（杜绝重复代码异味）**：
   - 严禁在各实体、DTO 或 Service 中重复手写私有 `requireNonBlank`、散乱判空或复制粘贴同一组业务校验；所有通用前置检查统一收口至 `DomainPreconditions`，复合输入直接复用已校验的 Command/Rule 对象。
   - 禁止卡着 Checkstyle 8 参数上限编写构造器或方法；参数超过 6 个时，一律使用 `Builder`、受控静态工厂或 `*Snapshot` 载体。
2. **失败原子性（Failure Atomicity）与无时序耦合反序列化**：
   - 多字段变更方法必须遵循**“先校验状态守卫与防覆写条件 $\rightarrow$ 将全部入参校验至局部变量 $\rightarrow$ 最后一次性写入字段”**的顺序，严禁抛异常前发生半截字段写入。
   - `M2` 持久化水合（Rehydration）严禁依赖多次 `setter` 的调用先后顺序，必须通过一次性校验完整不变式的 `*Snapshot` / `rehydrate(...)` 工厂原子还原对象。
3. **防范整数溢出、标准库默认陷阱与全角空白绕过**：
   - 涉及容量、库存求和与上下界校验时，必须使用 `long` 求和或 `Math.addExact`（防 `Integer.MAX_VALUE` 相加回绕为负数绕过上限检查）；严禁用 `Math.max(0, ...)` 掩盖非法负库存。
   - 字符串分隔解析一律使用 `split(delim, -1)` 并校验非空分段与非空结果集（防 `","` 或尾分隔符触发 `IndexOutOfBoundsException` / 静默放行）；向 `TreeMap` 装入外部 `Map` 前必须逐项校验非 `null` 键与合法值（防裸 `NullPointerException`），所有输入错误统一转化为 `ValidationException`。
   - 必填文本与去重键统一使用 `DomainPreconditions.requireNonBlank` 剥离 ASCII 与 Unicode 空白（含全角空格 `U+3000`），且仅调用兼容 `minSdk = 26` 的 API；外部实名认证接口地址必须校验为带有效主机的 `https://` URI。
4. **严守开闭区间边界、快照不可变性与统一 ID 语义**：
   - 时间与费率单调边界须严格区分 `<` 与 `<=`（如 `saleStartTime < eventTime`、`expiresAt > createdAt`、`createdAt <= payTime < expiresAt`、越临近开演退票费率严格递增 `>`）。
   - 已提审固化的费率快照、已支付订单的原始 `transactionId`、已发放门票的座位与二维码严禁被二次调用覆写；超时未付款 `CLOSED` 订单无延迟支付流水号严禁转为 `REFUNDED`；取消活动清退库存前须先留存违约基数快照；脱敏视图 DTO 严禁暴露硬编码默认费率的公有构造器。
   - 全系统外键与主键统一约定：`organizerId`、`inspectorId`、`adminId` 与 `UserAccount.userId` 保持同值对齐，消除跨层归属权比对歧义；所有核心实体与值对象须完整实现 `equals`/`hashCode`。
5. **单测深度与文档同步要求**：
   - 模块单测不能只测主路径，必须覆盖：**完整状态转换矩阵（合法 + 全部非法逆向）**、**开闭区间相等临界值**、**畸形输入/溢出/空键反例**，并显式断言**异常失败后原对象状态零污染**。
   - 若实现过程中精炼了方法签名或字段类型，须同步更新 `UML/*.puml` 及渲染图，杜绝设计与代码漂移。
