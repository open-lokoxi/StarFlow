# 整改 v12 续作开发流程（执行手册）

> 定位：把[整改方案](remediation-plan.md)第 5、8 章与[协作分工](collaboration.md)的分支模型落成可照做的步骤。本文**不新增**任何接口、字段、错误码或聚合口径；与冻结文档冲突时，以 `remediation-plan.md` 为准。
>
> 基线：`origin/feature/remediation-v12@94bc6f4`（2026-12-02，已含 C-G6 导入核心、A-G6 原子提交与 A-G7 生命周期）
>
> 覆盖范围：G5 收尾、G6 闭环、G7 生命周期、G8 验收。

## 1. 基线核对（2026-12-02 实测）

### 1.1 已落地

- 第 5 章共享契约：`application.query`、`application.statistics`、`domain.statistics`、`application.preferences` 下的 DTO/枚举/错误码。
- G2：`DefaultQueryService`、`DefaultStatisticsService`、`OverviewBarChartPanel`、`AnnualHeatmapPanel` 及针对性测试。
- G3：FlatLaf 主题、SVG 图标、`AppShell`、分类选择器、标签输入器、`ErrorMessageMapper`、右侧上下文栏。
- G4：记一笔双栏与 `EntryOverviewView` 接线。
- G5 仅交接状态契约：`BillsPageState`；`UiPreferencesStore` 与 `ui-preferences.json` 已可用。
- G6-C：CsvImportService、CSV 编码/表头识别、导入字段解析、去重与批量决策，已移植并合入集成分支。
- G6-A：`DefaultImportCommitService` 原子提交与导入提交测试。
- G7：`InstanceLock`、`StartupRecoveryService`、恢复诊断与受控退出已合入集成分支。
- `.\mvnw.cmd test`：**256 个用例，0 失败、0 错误、3 跳过**（headless 下 Swing 窗口测试）。

### 1.2 尚未具备（本流程要解决的真实缺口）

| 缺口 | 证据 | 归属 |
|---|---|---|
| 账单页仍是整改前页面 | `BillsView` 仍把快照全量账单直接填入表格，汇总标签还是“当前周期汇总：等待 C 的 QueryService”占位文案 | B / G5 |
| 导入页仍为占位 | C 的解析/预览核心和 A 的原子提交已合入，但 `StarFlowWindow` 尚未接入四阶段 UI | B / G6-B |
| 导入页为占位 | `StarFlowWindow` 的导入页是 `placeholder("…进入 G6 后启用…")` | B / G6-B |
| 生命周期界面仍需联调 | 锁/恢复服务与 App 启动接线已落地，B 侧诊断弹窗与完整 GUI 验收仍需配合 | A+B / G7 |
| 没有打包与异机验收 | `target/lib` 与另一台 JDK 21 Windows 机器演示未执行 | 全员 / G8 |

### 1.3 与冻结流程的偏差（先纠正，不改写历史）

- G1–G6-A 的提交直接落在 `feature/remediation-v12` 上，没有按 `collaboration.md` 的“短分支 + PR + 非作者评审”走；跟踪表仍停在“待评审/开发中”。
- `remediation-plan.md` §11 三方签字仍为“待签字”（G0 未正式闭环），而本地已有 `g1-contracts-frozen` 标签（是否已推送到远端待确认）。
- 处理方式：保留既有提交，用两次事后评审追认 G0 与 G1–G6-A；后续任务一律短分支 + PR。**不要在特性分支上补勾第 6 章复选框。**

## 2. 分支与同步模型

| 分支 | 所有者 | 范围 | 同步来源 | 合并去向 |
|---|---|---|---|---|
| `feature/remediation-v12` | 集成基线 | 已验证阶段成果，始终保持可编译 | `main` + 各成员 PR | G8 后 PR 到 `main` |
| `feature/c-g6-import-core`（本轮已创建） | C `@rogel-stone` | CSV 解析、列映射、去重、预览、批量决策 | `origin/feature/remediation-v12@1efd229` | PR 到集成分支 |
| `feature/b-g5-bills-ui`（待建） | B | `BillsView` 全量接线、双日历、筛选排序、导航轨、编辑/删除弹层、偏好记忆 | 同上 | PR 到集成分支 |
| `feature/a-g6-wiring`（待建） | A | 运行时装配替换（`StubImportService` → `DefaultImportService` + `DefaultImportCommitService`）与提交复核 | T1 合入后 | PR 到集成分支 |
| `feature/a-g7-lifecycle`（待建） | A+B | 单实例锁、启动恢复矩阵、受控退出 | G5 合入后的集成分支 | PR 到集成分支 |
| `chore/contract-update`（按需） | 触发者 | 只改契约 DTO、错误码或热点文件 | 集成分支 | 双人评审后先合入 |

铁律（`remediation-plan.md` §7.2）：

1. 成员不直接改写共享集成分支；每项任务从最新基线切短分支，推送后开 PR。
2. 一个分支只对应一个可评审目标，不跨分支 cherry-pick 未验收的半成品。
3. 热点文件单点变更：`pom.xml`、`AppContext.java`、`ErrorCode.java`、`ThemeManager.java`、`BillsView.java` 与第 5 章共享 DTO。
4. 同步已推送分支用 `merge`，不改写历史、不 `--force`。

## 3. 任务顺序

### 3.1 关键路径

```text
G5-B（BillsView 整改）──────────────┐
G6-C（本分支）→ G6-A 装配 → G6-B 四阶段 UI ─┴→ G6 联调
                                          └→ G7-A 生命周期（G5 合入后）
G5 + G6 + G7 → G8 全量验收
```

G5 与 G6-C 互不依赖，可立即并行；两者都只依赖已冻结的第 5 章契约。

### 3.2 任务与出口

| # | 任务 | 分支 | 主责 | 前置 | 出口条件 |
|---|---|---|---|---|---|
| T1 | G6-C 导入解析核心 | `feature/c-g6-import-core` | C | G1 契约 | §9.1 导入相关用例全绿；不写 `data.json`；C→A 互审 |
| T2 | G6-A 装配与提交复核 | `feature/a-g6-wiring` | A | T1 | 运行时使用 `DefaultImportService` + `DefaultImportCommitService`；保存失败零部分写入 |
| T3 | G5 账单页整改 | `feature/b-g5-bills-ui` | B | 无 | 双尺寸截图；三区域同口径（顶部摘要不塌缩）；UI 无第二套过滤/聚合 |
| T4 | G6-B 四阶段导入 UI | `feature/b-g6-import-ui` | B | T1、T2 | 预览 → 确认 → 行内修复 → 结果页与批次跳转全通 |
| T5 | G7 生命周期 | `feature/a-g7-lifecycle` | A+B | T3 | 锁竞争、备份恢复、双损坏保护、受控退出四项实测 |
| T6 | G8 全量验收 | 集成分支 | 全员 | T1–T5 | `clean verify` 全绿 + 打包含 FlatLaf + 异机演示 |

### 3.3 阶段统一出口（§10）

正常流程可用 + 错误反馈完整 + 重启持久化正确 + 针对性自动测试 + 文档/接口同步 + 非作者评审通过。纯视觉调整可不新增自动测试，但必须附 `1280×800` 与 `1440×900` 双尺寸证据。

## 4. 单项任务的标准动作

1. **认领登记**：在 `collaboration.md` 跟踪表补一行（负责人、协作者、分支、互审人、状态=开发中）；涉及共享契约先发 `chore/contract-update`。
2. **同步基线**：

   ```powershell
   git status --short
   git fetch origin
   git switch -c <task-branch> origin/feature/remediation-v12   # 新建
   git merge origin/feature/remediation-v12                     # 已有分支同步，用 merge
   ```

3. **实现**：只改自己包的写入范围（§7.1）。
4. **本地验证**：代码变更跑 `.\mvnw.cmd test`；发 PR 前跑 `.\mvnw.cmd clean verify`。
5. **提交**：`git diff` 检查 → 按路径 `git add` → `git diff --cached` → Conventional Commits（如 `feat(import): 实现 CSV 解析与预览`，正文 `Refs: EXT-UI-01`）。
6. **推送**：`git push -u origin <task-branch>`，禁止 `--force` / `--force-with-lease`。
7. **PR**：base 选 `feature/remediation-v12`；正文写任务、修改范围、验证命令与结果、未完成项、风险；指定非作者互审人。
8. **评审**：对照 §7.3 双人清单；后端附全绿日志，UI 附双尺寸截图；意见逐条回复，未解决不标记已解决。
9. **合并**：Squash；合并后回填跟踪表状态、PR 链接与最终 SHA。
10. **收尾**：切回集成分支同步最新基线，删除本地任务分支。

## 5. 本分支开工清单（`feature/c-g6-import-core`）

按 §5.6 冻结契约实现，**不改 DTO 结构**：

- [ ] 先读 `remediation-plan.md` §5.6、[导入格式](import-formats.md)与 `development.md` 导入章节。
- [ ] 新增 `infrastructure.importer`：编码探测（UTF-8 含 BOM / GBK）、平台前置说明行跳过、引号逗号与字段换行、金额清洗（`¥`/`￥`、千分位）、中性交易判定。
- [ ] `DefaultImportService` 实现 `inspectFile` / `buildPreview` / `updateRow` / `applyBatchDecision`。
- [ ] `dedupKey`：SHA-256 小写 64 位十六进制，`date|time|type|amountCent|normalizedPurpose`；库内与文件内重复都要识别，`duplicateSource` 用约定文案。
- [ ] `ImportSessionSummary.canCommit` 与 `commit` 预检同源，禁止 UI 另算门禁。
- [ ] 测试覆盖 §9.1 导入条目：BOM/GBK、前置说明行、引号逗号、行内改 `type`、冲突批处理、零条导入拒绝、计数等式、`IMPORT_PREVIEW_STALE`。
- [ ] 不碰 `AppContext.java` / `StarFlowApplication.java`（装配替换由 T2 单点完成）。
- [ ] 不直接写 `data.json`；提交只走 `CommitCoordinator`。
- [ ] PR 目标 `feature/remediation-v12`，互审人 A。

## 6. 禁止事项（摘要）

- 不在 UI 另算金额、分桶、重复指纹或导入汇总（B）。
- 不把 Web 原型展示字段塞进持久化实体，`data.json.schemaVersion` 保持 `1`。
- 不在个人功能分支顺手改第 5 章契约、`pom.xml` 依赖或 `ErrorCode`。
- 不提前勾 `remediation-plan.md` 第 6 章复选框；日常进度写 GitHub Issue。
- 不用设计稿或原型截图冒充 Java 实现证据。

## 7. 本机环境注意

- 当前 DSH 沙箱中 `.git` 为只读，`git switch/commit/fetch` 会报 `Permission denied`；提交与拉取需以完全权限执行。
- Maven 需写 `%USERPROFILE%\.m2` 并在首次构建时联网下载 FlatLaf；沙箱只允许写工作区时 `.\mvnw.cmd test` 会在 `~/.m2/repository/com/formdev` 失败。
- 工具链：JDK 21（enforcer 限定 `[21,22)`）、Maven 3.9.16–3.10。
- 2026-12-02 本机基线：256 用例通过、3 跳过、0 失败。
