# 三人协作与初始化分工

这是本项目第一次多人合作开发，所有成员都按新手流程执行。当前仓库已经把三位成员加入 GitHub 并授予基础读写权限，因此直接使用同一个 GitHub 仓库的任务分支和 Pull Request，不使用 fork。

统一流程见 [贡献入口](../CONTRIBUTING.md)、[开发规范](development-standards.md)和 [Git 规范](git-workflow.md)。本文件只维护角色职责，避免另写一套提交或分支规则。

## 初始化分工表

本表只记录初始角色分工和对应 GitHub 账号，不是开发 TODO 或任务进度表。具体 DEV/EXT 任务在下方的开发任务跟踪表逐项记录；GitHub Issue（如仓库启用了 Issues）和 PR 可作为讨论与变更记录的链接。不要把短期分支或临时互审安排写进本表。

首次填写步骤：三人在群组里确认长期角色后，由一名成员创建 `docs/team-assignments` 汇总分支。每位成员从该汇总分支的最新提交创建自己的登记分支（如 `docs/a-role-registration`），只修改自己的账号行并提交；推送后合并回 `docs/team-assignments`，不要直接改写公共汇总分支。三人信息齐全后，再从汇总分支向 `main` 提交 PR，由非作者成员评审并合并。后续只有成员或长期角色发生变化时才更新本表，仍按同样方式合入。

| 初始角色 | GitHub 账号 | 长期分工方向 |
|---|---|---|
| A：业务与存储 | `@CharOvO` | 领域业务、数据存储和应用装配 |
| B：页面与交互 | `@qwxy319` | Swing 页面、导航和交互流程 |
| C：统计与导入 | `@rogel-stone` | 统计计算、图表组件和账单导入 |

填写规则：

- `GitHub 账号`填写 GitHub 登录名，前面保留 `@`；不要填写密码、邮箱或访问令牌。
- 账号用于明确谁承担哪个长期角色；姓名不是协作流程的必填项。
- 本表不记录具体 DEV/EXT 任务、短期分支、评审人或开发状态，避免把长期分工和每次迭代混在一起。

成员或长期角色变动时更新对应账号与分工方向；不要修改或删除历史 Pull Request 的作者信息。

## 开发任务跟踪表

本表和上面的初始化分工表用途不同：每行代表一个范围明确、可单独评审的开发任务。DEV/EXT 大任务可以拆成多行；分支在任务开工后填写，PR 在创建后补充。任务完成后将状态改为“已合并”，PR 保留具体变更历史。

| DEV/EXT 编号与本次目标 | 负责人 | 协作者（可选） | 任务分支 | Issue（可选） | Pull Request | 互审人 | 状态 |
|---|---|---|---|---|---|---|---|
| `DEV-02：默认配置与 Clock 注入`（依赖 DEV-01） | `@CharOvO` | `—` | `feat/a-dev02-dev03` | `—` | 已合并 | `@待填写` | 已合并 |
| `DEV-03：六实体、枚举、校验与 ID 索引`（依赖 DEV-02） | `@CharOvO` | `—` | `feat/a-dev02-dev03` | `—` | 已合并 | `@待填写` | 已合并 |
| `DEV-08：BillQuery、排序与列表 DTO`（依赖 DEV-03 实体冻结） | `@rogel-stone` | `—` | 创建分支后填写 | `—` | 创建 PR 后填写 | `@待填写` | 待开始 |
| `DEV-09：周期分桶、每日聚合与日占比计算`（依赖 DEV-08） | `@rogel-stone` | `—` | 创建分支后填写 | `—` | 创建 PR 后填写 | `@待填写` | 待开始 |
| `DEV-06：导航、记账草稿和可替换服务连接`（依赖 DEV-01、DEV-03） | `@qwxy319` | `—` | `fix/dev-06-draft-lifecycle` | `—` | 已合并 | `@待填写` | 已合并 |
| `DEV-07-A：账单与元数据业务/存储`（本阶段成员 A 范围） | `@CharOvO` | `—` | `feature/dev-07-bill-metadata-business` | `—` | 已合并 | `@rogel-stone` | 已合并 |
| `G0：整改文档冻结与旧口径清理` | `@CharOvO` | `@qwxy319`、`@rogel-stone` | `docs/remediation-plan` | `—` | `944b2e7` 已推送，待评审 | `@qwxy319`、`@rogel-stone` | 待评审 |
| `G1：共享契约与底座落码` | `@CharOvO` | `@qwxy319`、`@rogel-stone` | `feature/remediation-v12` | `—` | `6fac442`，tag `g1-contracts-frozen` | `@待填写` | 待评审 |
| `G2：查询、统计与图表` | `@rogel-stone` | `@CharOvO`、`@qwxy319` | `feature/remediation-v12` | `—` | `ead5d72` | `@待填写` | 待评审 |
| `G3：FlatLaf 壳层与通用组件` | `@qwxy319` | `@CharOvO`、`@rogel-stone` | `feature/remediation-v12` | `—` | `206ed58` | `@待填写` | 待评审 |
| `G4：记一笔双栏与右侧上下文` | `@qwxy319` | `@CharOvO`、`@rogel-stone` | `feature/remediation-v12` | `—` | `0e10c53` | `@待填写` | 待评审 |
| `G5：账单详细整改` | `@qwxy319` | `@CharOvO`、`@rogel-stone` | `feature/remediation-v12` | `—` | `d2c23ae` 仅交接状态契约 | `@待填写` | 开发中 |
| `G6-C：CSV 解析与导入预览核心` | `@rogel-stone` | `@CharOvO` | `feature/c-g6-import-core` | `—` | 核心已移植并合入集成分支 `94bc6f4` | `@CharOvO` | 待复审 |
| `G6-A：导入原子提交` | `@CharOvO` | `@rogel-stone` | `feature/a-g6-import-commit` | `—` | 已合入 `47d5f56` | `@rogel-stone` | 已完成 |
| `G7-A：单实例锁与启动恢复` | `@CharOvO` | `@qwxy319` | `feature/a-g7-lifecycle` | `—` | 已合入 `c94af02` | `@qwxy319` | 已完成 |
| `G6-B：导入四阶段 UI 与批次跳转` | `@qwxy319` | `@CharOvO`、`@rogel-stone` | `feature/b-g6-import-ui` | `—` | 待创建 | `@rogel-stone` | 开发中 |

上面的任务行是当前已认领的真实任务；新增任务复制该格式逐项新增，未确定的信息保留占位。任务开始前确认负责人、目标、依赖和验收场景；任务分支创建后补上真实分支名，Issue/PR 创建后补上链接。Issue 可选；若仓库未启用 Issues，留空即可。互审人必须不是作者。状态使用“待开始、开发中、待评审、已合并、阻塞”；只在实际进入对应阶段时更新。不要将长期角色默认成每个任务的作者或评审人，每项任务都要按实际协作确认。

## 推荐分工

| 角色 | 主要职责 | 主写入范围 | 第一阶段交付 |
|---|---|---|---|
| A：业务与存储 | 模型校验、记账 CRUD、分类/标签业务、JSON 保存恢复、提交协调、路径与锁 | domain/model、domain/validation、application 中写入业务服务、infrastructure/persistence、bootstrap | 已冻结实体与校验、内存仓储、一次新增与重启恢复 |
| B：页面与交互 | 导航、记账表单、分类/标签弹层、列表、导入预览界面、草稿和主题 | ui 中除 component/statistics 以外的代码、页面 Presenter 和导航状态 | 三主页面、管理/编辑弹层、表单校验反馈、接入业务服务 |
| C：统计与导入 | 公共筛选、分桶聚合、联动计算、柱图/日历组件、CSV 适配、去重及导入业务 | domain/statistics、查询/统计/导入应用服务、infrastructure/importer、ui/component/statistics | 纯算法与固定样例、StatisticsView、可集成图表组件 |

这些子包是职责边界，不意味着业务类已经实现。当前已有 Maven/Wrapper、Swing 导航、AppPaths、Money、TimePrecision 和相应基础测试，后续不重复创建这些公共工具。

让 C 同时负责图表组件，是为了避免 B 承担全部界面工作，也减少统计口径与绘图实现的交接成本。B 负责将组件放进页面，C 负责组件内部绘制和命中事件；页面筛选/导航只由 B 集中管理。

## 共享部分的修改规则

- AppData、Bill、Result、BillQuery、StatisticsView、命令与仓储端口先共同评审，再由指定一人落文件。不要各自新增同名 DTO。
- A 牵头模型和存储端口；C 牵头查询/统计/导入 DTO；B 明确页面需要的错误信息、事件和展示状态。
- 公共契约变更先同步调用方；同时修改调用代码与测试，不留两套临时格式。
- 入口和最终装配由 A 维护；B 负责窗口及主题；C 不直接写 data.json，B 不自行聚合另一套金额。
- 分层使用普通构造器注入，不引入 DI、事件总线或插件框架。
- 每人负责自己模块的测试和文档，不把所有测试留给最后一个人。

## 并行开发顺序

1. JDK 21、Maven/Wrapper、依赖及业务规则已确认；三人认领角色，共同评审最小模型、端口、错误结构和 DTO。
2. A 实现内存仓储及记账业务；B 按收到的线框图完成表单和导航；C 用虚构固定账单实现查询与统计算法。
3. A 接安全文件保存；B 联调新增、失败保留草稿和编辑；C 提供柱图/日历组件，B 集成到账单页。
4. 收到真实结构的脱敏样本后，C 实现格式适配与预览；B 实现导入步骤 UI；A 检查复用同一个提交协调器。
5. A 主导恢复、锁和打包；B 统一交互与演示流程；C 验证统计边界、导入错误和大批次表现。

在共享契约未冻结时，B 可以推进不绑定模型的布局，C 可以整理可手算样例；不能用自定义临时实体抢跑，最后再靠复制字段拼接。

## 交付与互审

| 交付物 | 主责 | 互审重点 |
|---|---|---|
| 存储与事务 | A | C 检查失败/恢复；B 检查错误能否显示及草稿是否保留 |
| 页面与草稿 | B | A 检查服务边界；C 检查联动状态及统计请求参数 |
| 统计与图表 | C | B 检查交互和组件契约；A 检查金额与日期边界 |
| 导入 | C 核心、B 界面、A 事务审查 | 一起验证取消、重复候选、过期预览与整批失败 |

## 整改阶段的同步开发方案

整改不再由单人顺序完成全部页面。当前稳定集成基线为 `feature/remediation-v12@94bc6f4`；G1–G4、G6-C 导入核心、G6-A 原子提交和 G7 生命周期已推送，G5 仅完成 `BillsPageState` 交接契约。

### 分支模型

| 分支 | 所有者 | 范围 | 同步来源 | 合并去向 |
|---|---|---|---|---|
| `docs/remediation-plan` | A | G0 文档与冻结契约 | `main` | PR 到 `main` |
| `feature/remediation-v12` | 集成分支 | 已验证的 A/B/C 阶段成果，保持可编译 | `main`，并接收各成员 PR | PR 到 `main` |
| `feature/b-g5-bills-ui`（待 B 创建） | B | `BillsView`、账单页交互、编辑弹层、导航轨、偏好接入 | `feature/remediation-v12` | PR 到 `feature/remediation-v12` |
| `feature/a-g6-import-commit` | A | 导入原子提交、事务边界、错误码和测试 | `feature/remediation-v12` | PR 到 `feature/remediation-v12` |
| `feature/a-g7-lifecycle`（后续） | A | 单实例锁、启动恢复、受控退出 | 通过评审的 `feature/remediation-v12` | PR 到 `feature/remediation-v12` |
| `feature/c-g6-import-core`（建议） | C | CSV 解析、映射、去重、预览汇总 | `feature/remediation-v12` | PR 到 `feature/remediation-v12` |

成员不直接改写共享集成分支。每项任务从最新集成基线切短分支，推送后开 PR；集成负责人只接受“编译通过 + 针对性测试 + 非作者评审”的 PR。

### DEV-08 / DEV-09 / DEV-10 的收口

这三条旧分支不能再直接合并：

| 旧分支 | 现状 | 处理 |
|---|---|---|
| `origin/feature/dev-08-query-dto` | 单值 `BillQuery`、旧 `QueryService`、旧 `BillView` | 由 G1 冻结契约和 G2 的 `DefaultQueryService` 替代；分支归档 |
| `origin/feature/dev-09-period-buckets` | 旧 `StatisticsContext/View`、无外层范围与扇区判断 | 由 G1/G2 的裁剪不变式与三口径 `DefaultStatisticsService` 替代；分支归档 |
| `origin/feature/dev-10-chart-components` | 与 dev-09 同一提交，没有图表组件 | 由 G2 的 `OverviewBarChartPanel` / `AnnualHeatmapPanel` 替代；分支归档 |

处置规则：

- 不把三条旧分支合并进 `feature/remediation-v12`，否则会重新引入单值筛选、旧统计 DTO 和无外层范围的算法。
- DEV-08/09/10 的旧验收结论标记为“已被整改接口覆盖”；保留分支和提交用于追溯，不删除共享历史。
- B 不再重写查询/统计/图表组件，而是从最新 `origin/feature/remediation-v12` 创建 `feature/b-g5-bills-ui`，完成 DEV-11/G5 的页面接线。
- C 若认为旧分支中仍有未覆盖的测试样例，先在自己的新分支中逐项补成新契约测试，不直接 cherry-pick 旧 DTO。
- 只有新契约测试全部通过并完成 A/B 互审后，旧分支才可标记归档；归档不等于删除远端分支。

### 日常同步节奏

1. **每日开始**：先 `git fetch origin`，从 `origin/feature/remediation-v12` 创建或 rebase 当前任务分支；不跨分支 cherry-pick 未验收的半成品。
2. **每日结束**：推送任务分支；在开发任务跟踪表更新状态、最后提交 SHA、未完成项和互审人。
3. **共享契约变更**：先开 `chore/contract-update` 短分支，只改 DTO/接口/错误码及调用方，A/B/C 双人评审后再进入集成分支；个人功能分支随后 rebase。
4. **集成检查点**：每个阶段 Gx 完成后统一更新 `development.md` 13.5/17 与 UI 规格第 17 节，不把计划项写成已完成。
5. **冲突处理**：`pom.xml`、`AppContext.java`、`ErrorCode.java`、`ThemeManager.java`、`BillsView.java` 与第 5 章共享 DTO 采用单点变更；发生冲突时由该文件当前维护者合并，不各自保留两套实现。

### 成员 A 的接续顺序

1. 基于 `feature/remediation-v12@d2c23ae` 使用 `feature/a-g6-import-commit`，先补齐 `ImportService.commit` 的原子提交、revision 校验、去重计数和失败零部分写入测试。
2. 等待 C 提供可提交的 `ImportSession` 预览后联调；A 不实现 CSV 列识别、分类建议或四阶段 UI。
3. G6 通过 A/C 互审后，再从当时最新的集成基线创建 `feature/a-g7-lifecycle`，实现锁、恢复矩阵和受控退出。
4. B 完成后通过 PR 将 G5 合入集成分支；A 在 G7 开始前必须 rebase 到包含 G5 的集成基线。

### 交接边界

- B 继续 G5：`BillsView` 接线、双图表布局、双日历、筛选排序、分组列表、导航轨、编辑弹层和 `UiPreferencesStore` 偏好，不从 A 的分支复制临时 UI。
- C 继续 G6 核心：`ImportService.inspectFile/buildPreview/updateRow/applyBatchDecision` 与 CSV/去重算法，不直接写 `data.json`。
- A 继续 G6 事务：`ImportService.commit`、`CommitCoordinator` 复用、失败恢复和计数校验，不承担导入页面交互。
- 任何一方发现冻结契约需要变化，先停止实现并发起契约短分支评审，不在业务提交中顺带改名或改字段。

当前 A、B、C 的 GitHub 账号已登记，初始化分工表已完成；具体开发任务另在开发任务跟踪表逐项记录负责人、协作者、互审人、分支和 PR，并按 Git 协作流程推进。
