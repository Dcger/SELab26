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
            ├── service/             # 各业务模块单元测试、状态机穷举测试、并发零超卖压测
            └── simulation/          # 基于 corner_case.md 的多角色多轮交互模拟用户压测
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

## 5. 研发推进与质量验收工作流

1. **契约先行（Stub & Javadoc 规约）**：依据 UML 先建立全部包、类/接口、方法签名、参数/返回值类型及 Javadoc 前置/后置/异常契约。
2. **逐模块实现 + 同步单测**：**每完成一个业务模块（如 `model`、`EventService`、`TicketOrderService` 等），必须同步补全对应的 JUnit 单元测试**，立即运行 `./gradlew checkstyle testDebugUnitTest` 通过后方可进入下一模块。
3. **模拟用户多轮压测（`corner_case.md`）**：核心业务与持久化跑通后，Agent 必须逐条对照 `corner_case.md` 中的全部极端场景，在 `src/test/.../simulation/` 中扮演多角色用户生成多轮交互输入序列压测状态机、并发竞态与权限边界。
4. **人工实测验收（`docs/acceptance-plan.md`）**：交付前先通过 `./gradlew check assembleDebug countLoc` 全量门禁，再对照 `docs/acceptance-plan.md` 供人工在模拟器/界面上逐条核验打勾。
