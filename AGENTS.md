# AGENTS.md — 活动票务与报名系统开发规范与协作指南

本文档是本仓库（**单机全功能 Android App + 精简 UI** 方案）的工程准则。所有开发者与大模型智能体（Agent）在生成业务代码、编写单元测试、模拟用户测试、检查代码风格与重构代码异味时，必须严格遵守本文档约定。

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
- **代码风格与异味检测器**：Checkstyle `10.20.1`（Google Java Style，配置文件：`config/checkstyle/checkstyle.xml`）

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
├── UML/                             # 系统设计图（类图、构件图、用例图、时序图 .puml & .png）
├── config/checkstyle/checkstyle.xml # Google Java Style + 代码异味检测规则
├── scripts/count_loc.py             # 手写有效 Java 代码行数统计脚本（排除 XML 与生成代码）
└── app/
    ├── build.gradle                 # Android 应用、Checkstyle 与测试配置
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/                 # 精简 XML 布局与字符串资源（不计入 1500 行代码量）
        │   └── java/com/courseproj/ticketing/
        │       ├── TicketingApplication.java
        │       ├── model/           # 领域实体、值对象(Money)与状态枚举（对应类图 Entity 包）
        │       ├── dto/             # 脱敏视图对象与查询条件封装（防余票/隐私泄露）
        │       ├── exception/       # 业务异常体系（越权、非法状态流转、库存不足、参数错误等）
        │       ├── repository/      # 纯 Java 仓储接口与事务执行器接口（隔离存储细节）
        │       ├── gateway/         # 外部实名认证与平台托管支付接口及单机模拟实现
        │       ├── service/         # 核心业务服务层（纯 Java，对应类图与构件图 7 大 Service）
        │       ├── infra/db/        # Room SQLite 数据库、DAO 及 Repository 持久化实现
        │       ├── di/              # 单机依赖装配容器与预置演示数据初始化（AppContainer）
        │       └── ui/              # 精简 Android 界面层（薄视图，严禁写业务规则）
        │           ├── auth/        # 登录、注册（公安实名模拟）与快速角色演示入口
        │           ├── client/      # 活动参与者与活动组织方界面模块（ClientUI）
        │           ├── scanner/     # 现场检票员扫码/输码单次核验界面模块（ScannerUI）
        │           ├── admin/       # 平台管理员规则配置、活动审核、资金结算与审计界面（AdminConsoleUI）
        │           └── common/      # 二维码 Bitmap 渲染工具与通用列表适配器
        └── test/java/com/courseproj/ticketing/
            ├── service/             # 各业务模块单元测试、状态机穷举测试、并发零超卖压测
            └── simulation/          # LLM 模拟四类角色全生命周期交互测试场景
```

### 分层依赖铁律
1. **依赖单向流动**：`ui` $\rightarrow$ `di` $\rightarrow$ `service` $\rightarrow$ `{model, dto, exception, repository(接口), gateway(接口)}`；`infra/db` 实现 `repository` 接口。
2. **纯 Java 业务核心隔离**：`model/`、`dto/`、`exception/`、`repository/`、`gateway/`、`service/` **必须是 100% 纯 Java 17 代码，严禁出现任何 `import android.*`**。这保证了全部业务逻辑与高并发压测无需启动模拟器即可通过 JUnit 毫秒级运行。
3. **与 UML 严格对齐**：核心类名须与 `UML/class_diagram.puml` 和 `UML/component_diagram.puml` 保持一致（如 `AuthService`、`EventService`、`TicketOrderService`、`WaitlistService`、`CheckInService`、`CommentService`、`SettlementService`、`ThirdPartyAuthGateway`、`PaymentGateway`）。

---

## 3. 构建、运行、单测与 Linter 精确命令

所有命令均在仓库根目录 `/home/dcger/CourseProj/软件工程/01` 下执行：

### 3.1 代码风格与静态检查（Linter）
```bash
# 运行 Checkstyle（Google Java Style + 代码异味检测，0 警告 0 错误方可通过）
./gradlew checkstyle

# 运行 Android Lint 静态缺陷扫描
./gradlew lintDebug
```

### 3.2 单元测试与全量门禁
```bash
# 运行全部 JVM 单元测试（含业务单测、并发抢票压测、LLM 模拟用户测试）
./gradlew testDebugUnitTest

# 运行单个测试类或单个测试方法
./gradlew testDebugUnitTest --tests "com.courseproj.ticketing.ToolchainSanityTest"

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
# 后台启动预置 Android 15 模拟器（首次或需要界面演示时使用）
~/Android/Sdk/emulator/emulator -avd ticket_api35 &

# 等待设备就绪后安装并启动应用
adb wait-for-device
./gradlew installDebug
adb shell am start -n com.courseproj.ticketing/.ui.auth.MainActivity
```

---

## 4. 硬性编码规范与禁止项

### 4.1 代码风格与消除代码异味硬指标（由 `./gradlew checkstyle` 强制拦截）
1. **排版格式**：统一使用 **2 个空格缩进**，严禁使用 Tab 字符；UTF-8 编码；单行最大长度 **100 字符**；采用 K&R 大括号风格，所有 `if`/`else`/`for`/`while` 即使只有一行也必须加 `{}`。
2. **Import 规范**：**严禁通配符导入**（如 `import java.util.*;`），严禁保留未使用的 `import`。
3. **命名规范**：包名全小写；类名 `UpperCamelCase`；方法名与局部变量 `lowerCamelCase`；常量 `UPPER_SNAKE_CASE`。
4. **反代码异味（Code Smells）限制**：
   - 单文件总行数 `<= 600` 行（防止上帝类 `God Class`）；
   - 单方法非空行数 `<= 80` 行（超长流程须提炼语义化私有子方法）；
   - 方法参数个数 `<= 8` 个（参数过多时须封装 Command / Request DTO）；
   - 单方法圈复杂度（`CyclomaticComplexity`）`<= 15`；
   - 严禁空 `catch` 块（除非显式命名为 `expected` 或 `ignored` 并注释原因）；严禁使用 `==` 比较字符串字面量；`switch` 语句必须包含 `default` 分支。

### 4.2 实验要求与业务安全红线（严禁违反）
1. **有效代码量红线**：
   - `app/src/main/java` 下手写有效 Java 代码（扣除非空行与纯注释行后）必须 **大于 1500 行**（测试代码单独统计展示）。
   - **严禁**将 XML 布局、自动生成类（`R.java`、Room `*_Impl.java`）计入代码量；**严禁**通过无意义重复废代码凑行数。
2. **实体与服务职责边界**：
   - `model/` 中的实体类只允许包含数据字段与仅依赖自身字段的状态/规则计算方法（如 `Ticket.canTransitTo()`、`Event.getRemainingStatus()`），**严禁**在实体类中调用 Repository、Gateway 或锁。
   - `ui/` 中的 `Activity`/`Fragment`/`Adapter` 只做界面渲染与输入转发，**严禁**在 UI 层直接写库存计算、手续费计算或越过 `Service` 直接读写数据库。
3. **资金计算精度红线**：
   - 票价、订单金额、佣金、推迟/取消赔偿金、阶梯退票手续费等一切金额运算，**必须使用封装 `BigDecimal`（保留两位小数 `RoundingMode.HALF_UP`）或整型“分”的 `Money` 值对象**，**严禁使用 `float` 或 `double` 直接计算金额**。
4. **隐私最小化与余票脱敏红线（`REQ-002`、`REQ-004`、`REQ-020`）**：
   - 本地数据库表、内存实体与审计日志中**绝对禁止存储用户真实姓名与身份证号**（账号仅存 `userId`、`username`、`passwordHash`、`phone` 与布尔型核验标志）。
   - 面向普通参与者的活动列表与详情 DTO **绝对禁止返回精确剩余票数**，只能返回 `AMPLE`（充裕 `>30%`）、`TIGHT`（紧张 `<=30%`）、`SOLD_OUT`（无票 `0`）。
   - 面向活动组织方与检票人员的统计/核验接口**绝对禁止返回购票用户真实姓名与完整手机号**（检票接口仅返回有效/无效状态，统计接口仅返回按日销量汇总、总人数与收入）。
5. **并发一致性、状态机与权限不可篡改红线（`REQ-001`、`REQ-006`、`REQ-013`、`REQ-016`、`REQ-017`）**：
   - 购票库存预占、支付确认出票、超时释放、退票触发候补递补、现场单次扫码核验必须在**同一把业务锁及数据库事务**内原子完成，保证 **0 超卖、0 少卖、门票 `ticketId` 全局唯一、二维码仅单次核验有效**。
   - 严禁逆向非法状态流转（如 `CHECKED_IN -> REFUNDED`、`EXPIRED -> REFUNDED`、`REFUNDED -> CHECKED_IN`）。
   - 所有业务方法入口必须校验当前操作者 `UserRole`；**严禁**提供组织方修改已发布活动票价、组织方删除用户评论、组织方以平台身份发评、资金转入管理员个人账户、或任何角色修改/删除 `AuditLog` 的功能或后门。
6. **每次提交代码前的强制自检流程**：
   - 任何功能或测试修改完成后，必须依次执行 `./gradlew checkstyle` 与 `./gradlew testDebugUnitTest` 并确保全部通过（Exit Code `0`），方可认为任务完成。
