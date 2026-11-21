# 星记 StarFlow

面向 Windows 的本地 Java 记账应用。首版使用 JDK 自带的 Swing/AWT，根包为 `com.starflow`；后续再引入第三方 UI 库美化。

## 当前完成范围

- Maven 单工程、官方 Maven Wrapper、JDK 21 编译约束和固定版本依赖。
- EDT 启动入口、记一笔/账单详细/导入账单三项导航和 AI 区域占位，集中主题入口。
- 默认数据目录与 `--data-dir` 参数解析；启动加载或首次初始化 `data.json`，记账草稿使用独立文件。
- 人民币金额精确转换/格式化、`TimePrecision` 枚举和 JUnit 边界测试。
- 六实体与引用校验、严格 JSON 编解码、原子文件保存与备份恢复。
- DEV-05 的应用层 `Result<T>`、当前快照存储、非阻塞提交门禁、提交协调器、同步变更通知及偏好重放入口。
- DEV-06 记账草稿：最多一份，明确选择“保存”时写入 `draft.json`，不自动保存、不进入账本；启动后进入记一笔时恢复，离开/退出时按“保存 / 不保存”处理。
- DEV-07 成员 A 业务/存储：账单新增/编辑/删除、分类/标签增改启停删、默认分类、引用迁移/清理、`submissionId` 幂等、`baseRevision` 冲突、启动加载和应用服务装配。
- DEV-08 账单查询：`QueryService`/`DefaultQueryService`、`BillQuery`、`BillView` 与 `DateRange`；公共筛选、关键词匹配、三级排序和展示字段解析，标签顺序与 DEV-07 的 `DisplayNameOrder` 一致，尚未接入页面。
- DEV-09 统计：`StatisticsService`/`DefaultStatisticsService`、`StatisticsContext`、`SelectionState`、`StatisticsView` 与 `PeriodBuckets`/`DailyTotal`/`AmountShare` 等值对象；年月周分桶、全年日聚合与日占比，纯 Java，尚未接入页面。
- 开发规格、已确认决策、推荐分工和参考资料入口。

当前已完成数据与存储底座、DEV-06 草稿生命周期、DEV-07 成员 A 的账单/元数据/存储范围，并落地 DEV-08 查询契约与 DEV-09 统计算法（均待评审、未接页面）。

## 工具链与依赖

| 项目 | 固定版本 / 要求 |
|---|---|
| JDK | 21；本次环境为 21.0.12.1；`JAVA_HOME` 必须指向 JDK 21 |
| Maven | 3.9.16，通过 Wrapper 使用；不需要另行安装 Maven |
| Maven Wrapper | 3.3.4，official only-script，分发包 SHA-256 已固定 |
| Jackson | BOM 2.21.8，databind + jsr310；账本 JSON 编解码已实现 |
| Apache Commons CSV | 1.14.1；仅引入依赖，尚无平台适配器 |
| JUnit Jupiter | BOM 6.1.3，仅用于测试 |

版本集中在 `pom.xml`；没有引入 JavaFX、第三方主题库或 Excel 库。构建插件版本也已显式固定。首轮构建需要联网下载 Maven 和依赖，后续使用本地缓存；无全局 Maven 安装操作。

## 新成员首次准备

1. 接受 GitHub 仓库成员邀请，并安装 Git for Windows。
2. 安装包含 `javac` 的 JDK 21（不要只装 JRE）。在 Windows 用户环境变量中将 `JAVA_HOME` 设置为 JDK 安装目录（不包含 `bin`），并将 `%JAVA_HOME%\bin` 加入 `Path`。保存后重新打开 PowerShell。
3. 在 PowerShell 验证 Java 版本，并克隆团队仓库。团队成员直接从同一个 GitHub 仓库克隆，不使用 fork：

```powershell
java -version
javac -version
$env:JAVA_HOME
Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe')
git clone https://github.com/open-lokoxi/StarFlow.git
Set-Location .\StarFlow
.\mvnw.cmd --version
.\mvnw.cmd clean verify
```

`java -version` 和 `javac -version` 都应显示 21，`Test-Path` 应返回 `True`。如果检查失败，请在 Windows“环境变量”设置中修正 `JAVA_HOME` 和 `Path`，然后重新打开 PowerShell。最后两条 Maven 命令会通过 Wrapper 获取指定 Maven 和依赖；首次运行需要网络。若 Maven 报告 Java 版本不符，先检查 `JAVA_HOME`，不要另装全局 Maven，也不要在 IDE 中单独改依赖。

第一次协作先通过 PR 在[初始化分工表](docs/collaboration.md)登记 GitHub 账号和长期角色；之后每项开发任务在独立的[开发任务跟踪表](docs/collaboration.md#开发任务跟踪表)登记负责人、协作者、分支、PR 和互审人，并按[Git 协作步骤](docs/git-workflow.md)完成评审与合并。不要直接向 `main` 推送。

## 构建、测试与运行

以下命令在仓库根目录的 PowerShell 执行：

```powershell
java -version
.\mvnw.cmd --version
.\mvnw.cmd test
.\mvnw.cmd clean verify
java -jar .\target\starflow-0.1.0-SNAPSHOT.jar --help
java -jar .\target\starflow-0.1.0-SNAPSHOT.jar
```

开发期也可运行 `.\mvnw.cmd compile exec:java`。在 IntelliJ 中打开根 `pom.xml` 或执行“添加为 Maven 项目”，选择 JDK 21、使用 Maven Wrapper；随后运行 `com.starflow.App`。`pom.xml` 是团队构建配置的唯一来源，不再手动添加库或各自维护一套依赖。

`package`/`verify` 生成主 JAR 与同级 `target/lib/` 运行时依赖。复制运行产物时必须同时复制 JAR 和 `lib/`，保持相对位置。当前交付仍要求目标机安装 JDK/JRE 21，尚未生成带运行时的 Windows 安装包。

测试运行在 headless 模式，不弹窗。目录测试仅使用临时目录；测试成功不代表业务/持久化或 GUI 已验收。输出目录和本地缓存不纳入 Git。

验证记录（2026-11-28）：`.\mvnw.cmd clean verify` 通过，171 个测试、0 失败、0 错误、0 跳过；打包生成的 JAR 与 `target/lib/` 依赖齐全，`--help` 退出 0，相对 `--data-dir` 参数退出 2。DEV-07 成员 A 的自动验证覆盖业务提交、幂等、冲突、引用迁移、启动与重启加载。

验证记录（2026-11-30）：DEV-08 合并最新 `main` 后，`.\mvnw.cmd clean verify` 通过，252 个测试、0 失败、0 错误、3 跳过（headless 下跳过的 `StarFlowWindowTest`）；JAR 打包成功。查询契约已适配 `Bill.submissionId`、`Category`/`Tag` 移除 `sortOrder`、`Settings` 默认分类字段。

验证记录（2026-11-30）：DEV-09 合并 `main` 与 DEV-08 后，`.\mvnw.cmd clean verify` 通过，285 个测试、0 失败、0 错误、3 跳过；JAR 打包成功。分桶、日聚合与日占比复用 DEV-08 的查询结果，统计服务未接入页面。

## 数据目录

默认解析为 `%LOCALAPPDATA%/StarFlow/`。覆盖示例：

```powershell
java -jar .\target\starflow-0.1.0-SNAPSHOT.jar "--data-dir=C:/StarFlow-demo/我的账本"
```

显式目录必须为绝对路径，包含空格时把整个参数加引号。空值、相对路径、重复参数和未知参数会报错；默认环境变量缺失时不会退回当前工作目录。目录只做词法规范化，尚不检查权限或获取单实例锁；路径显示在窗口底部状态提示的悬浮说明中。启动时只在 `data.json`、备份、账本临时文件和 recovery 证据均不存在时初始化并立即保存；主文件损坏、读取状态不明或存在备份/tmp/recovery 残留时停止启动，不覆盖也不自动恢复。用户明确保存记账草稿时，应用在该目录创建/原子替换 `draft.json`，临时文件使用同目录 `draft-*.tmp` 并在成功后移除。草稿不参与 `data.json`、备份或账本 revision。

## 资料入口

开始协作前先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，其中汇总开发、分支、提交和评审流程。代码格式由 .editorconfig 与 .gitattributes 约定；尚未安装格式化器、提交钩子或自动 CI。

| 内容 | 路径 | 当前状态 |
|---|---|---|
| 开发规格 | [docs/development.md](docs/development.md) | 工程与业务基线已确认；DEV-07 成员 A 的账单/元数据业务与存储实现已落地 |
| 决策记录 | [docs/decisions.md](docs/decisions.md) | 确认范围及未实现能力 |
| 推荐分工 | [docs/collaboration.md](docs/collaboration.md) | 待组内认领 |
| 开发规范 | [docs/development-standards.md](docs/development-standards.md) | 编码、架构、线程、数据与测试要求 |
| Git 规范 | [docs/git-workflow.md](docs/git-workflow.md) | 分支、提交、暂存、评审和合并 |
| 变更评审模板 | [docs/templates/change-request.md](docs/templates/change-request.md) | 平台无关，提交评审时填写 |
| 第一版线框图 | [docs/design/wireframes/](docs/design/wireframes/README.md) | 已提交 SVG 源文件与 PNG 预览；页面细节仍需实现时核对 |
| 网页原型 | [docs/design/frontend-prototype/](docs/design/frontend-prototype/README.md) | 后续提供 |
| 脱敏导入样本 | [docs/import-samples/](docs/import-samples/README.md) | 后续提供，样本默认不纳入 Git |
| 导入支持说明 | [docs/import-formats.md](docs/import-formats.md) | 当前不支持任何导入格式 |

原 `src/development.md` 已迁移，后续只维护 `docs/development.md`。下一步由成员在[初始化分工表](docs/collaboration.md)填写 GitHub 账号并确认长期角色；再逐项认领开发任务、共同评审共享模型/接口。B 可先依据已提交线框图推进不绑定模型的页面布局。
