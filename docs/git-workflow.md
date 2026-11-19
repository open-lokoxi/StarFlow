# Git 协作与提交规范

本项目采用 `main` + 短期任务分支 + GitHub Pull Request（PR）的协同流程，不额外建立长期 `develop` 或每个人永久持有的个人分支。三位成员已经是同一个 GitHub 仓库的成员，直接克隆仓库、推送自己的任务分支并发起 PR；不使用 fork。

所有改动（包括文档和分工表填写）都从任务分支通过 PR 合入 `main`，不直接向 `main` 推送。PR 让其他成员看到差异、提出问题并确认验证结果；仓库成员有写入权限不代表可以跳过评审。当前远端分支保护和 CI 状态尚未核实，因此以下团队约定需要成员互相遵守，不能假设 GitHub 已自动阻止不合规合并。

## 1. 分支规范

`main` 是团队共享基线，应保持可构建、可测试、可演示。所有日常修改通过任务分支评审合并，不直接向 `main` 推送。

分支格式：type/task-id-short-description，使用小写英文、数字和连字符。

| 类型 | 用途 | 示例 |
|---|---|---|
| feature | 新功能 | feature/dev-04-json-storage |
| fix | 缺陷修复 | fix/dev-09-month-boundary |
| refactor | 不改变外部行为的重构 | refactor/dev-08-query-filter |
| test | 测试补充 | test/dev-02-data-paths |
| docs | 文档变更 | docs/contribution-guide |
| chore | 构建、依赖或工具维护 | chore/maven-wrapper |

没有 DEV/EXT 编号的小型维护任务可以省略编号，但必须说明目的。一个分支只解决一个可评审目标；跨度较大的 DEV 任务可以拆成多个小变更。

### 1.1 首次克隆与初始化分工登记

接受 GitHub 仓库邀请并准备好 Git、JDK 21 后，在 PowerShell 执行以下命令。克隆团队仓库本身只需做一次：

```powershell
git clone https://github.com/open-lokoxi/StarFlow.git
Set-Location .\StarFlow
git status --short
git switch main
git pull --ff-only origin main
.\mvnw.cmd clean verify
```

如果 `git status --short` 有输出，先弄清楚这些改动属于谁；不要 reset、clean、stash 或覆盖不认识的内容。构建通过后，三人先商量长期角色，再按[初始化分工表](collaboration.md#初始化分工表)登记 GitHub 账号。首次由一名成员创建 `docs/team-assignments` 汇总分支；其他成员各自从汇总分支的最新提交创建个人登记分支（如 `docs/b-role-registration`），只改自己的行，推送后合并回汇总分支。不要同时直接推送公共汇总分支。三人信息齐全后，再从汇总分支向 `main` 发 PR，由非作者成员评审并合并，其他成员再同步 `main`。此表只记录长期角色，不记录具体任务状态、互审安排或任务分支。

首次提交前检查 Git 作者信息：

```powershell
git config user.name
git config user.email
```

若命令没有显示你自己的姓名和 GitHub 可识别的邮箱，在本仓库单独设置；不要填写密码或访问令牌：

```powershell
git config --local user.name 'Your Name'
git config --local user.email 'your-github-associated-email'
```

Git 提交作者名称/邮箱用于提交记录，初始化分工表中的 `@GitHub用户名` 用于对应长期角色；具体任务的负责人和评审人记录在开发任务跟踪表及对应 PR 中，两者不要混为一谈。

### 1.2 每个任务创建分支

开始每一项新工作前，确认自己的工作区没有未提交或未认领的改动，从最新 `origin/main` 新建一个短期分支。分支名示例：

```powershell
git status --short
git switch main
git pull --ff-only origin main
git switch -c feature/dev-03-domain-model
```

将示例任务号和简述替换成认领的真实任务。一个分支只做一个可评审目标；同一任务的代码、测试和必要文档可以放在一起。如果 `git pull` 提示冲突或工作区不干净，先停下来检查，不要强行继续。克隆后已经存在 `main` 和 `origin`，无需执行 fork 或添加第二个远端。

## 2. 共享文件与同步

- 认领具体 DEV/EXT 任务时记录负责人、主写入目录、依赖接口和验收标准；修改共享实体、DTO、pom.xml、决策记录前先通知其他成员。
- 在[开发任务跟踪表](collaboration.md#开发任务跟踪表)记录具体任务负责人、协作者、互审人、分支、PR 和状态；如使用 GitHub Issue，也填写 Issue 链接。初始化分工表只记录长期角色。发现同一文件多人同时修改，先在群组中协调主写入者或拆分提交。
- 不把“由谁维护”理解为只有那个人能改；跨职责变更必须找对应成员互审。
- 任务分支都推送到共同的 `origin`，按共享分支对待；同步主线使用 merge，不 rebase 或改写已推送的分支历史。
- 不强推 `main` 或任务分支；禁止使用 `--force` 和 `--force-with-lease`。
- 冲突必须理解双方目的后解决，并重新检查编译、测试、协议和样例。禁止整文件选 ours/theirs 来绕过业务冲突。
- 已合入 main 的错误通过后续修复或 revert 处理，不用 reset 改写共享历史。

## 3. 从任务到 Pull Request 的流程

所有成员都是新手时，按本节顺序操作；不确定时先停下并询问，不要清理或覆盖未知改动。

### 3.1 认领并创建任务分支

先在开发规格中确认 DEV/EXT 任务，再在群组确认本次负责人、协作人、互审人、依赖和验收场景，并在[开发任务跟踪表](collaboration.md#开发任务跟踪表)新增一行。任务开始后填实际分支名，PR 创建后补 PR 链接；不要把这些每次变化的信息写入初始化分工表。开始前说明任务与预计修改范围；共享实体、DTO、`pom.xml`、JSON 协议先取得团队确认。每项任务创建独立短期分支：

```powershell
git status --short
git switch main
git pull --ff-only origin main
git switch -c feature/dev-03-domain-model
```

将示例分支名替换为实际认领任务名。若工作区有改动，先确认所有者和用途；不要直接 reset、clean、stash 或覆盖不认识的修改。一个分支只对应一个可评审目标。

### 3.2 修改、检查和提交

代码、测试和必要文档一起完成后，检查差异、运行验证，再明确暂存本任务文件并提交：

```powershell
git status --short
git diff
git diff --check
.\mvnw.cmd test
git add -- src/main/java/com/starflow/domain/Bill.java src/test/java/com/starflow/domain/BillTest.java
git diff --cached --stat
git diff --cached
git diff --cached --check
git commit -m 'feat(domain): 新增账单实体校验'
```

上例路径、测试范围和提交内容是示例，使用时按实际变更替换；不要直接 `git add .`。代码或构建变更在发 PR 前必须通过 `.\mvnw.cmd clean verify`。纯文档变更可以不运行 Java 构建，但仍须检查链接、命令和差异。

### 3.3 推送自己的分支

第一次推送时设置远端跟踪关系：

```powershell
git branch --show-current
git push --set-upstream origin feature/dev-03-domain-model
```

本地再次修改并提交后，在同一分支执行 `git push`。只推送自己的任务分支；不要推送 `main`，不要对共享分支使用 `--force`。

### 3.4 在 GitHub 创建 Pull Request

打开 GitHub 上的 StarFlow 仓库，选择 **Pull requests → New pull request**，设置 **base: main**、**compare: 自己的任务分支**。不需要 fork，也不添加 `upstream` 远端。

PR 标题使用规范提交标题。正文说明关联 DEV/EXT 任务、负责人/协作者、修改目的与范围、验证命令和结果、未完成项及风险；可复制[变更评审模板](templates/change-request.md)。与团队确认一位非作者评审人，并在 PR 中指定；共享接口变更时通知受影响成员。创建后作者先看 **Files changed**，检查有没有误提交本机配置或不相关文件。

### 3.5 评审和修改

评审人对照任务验收条件检查行为、边界、数据兼容、线程、测试和文档。作者收到修改意见后，在同一分支修改、测试、提交并 `git push`；原 PR 会自动更新，不要另开重复 PR。修改后在对应评论回复处理方式，并请评审人复查。意见未解决或不确定时先讨论，不要标为已解决。至少一位非作者成员批准后才可进入合并。

### 3.6 合并前同步最新 main

PR 评审期间若 `main` 有新提交，由作者在任务分支合并最新主线；新手优先使用 merge，不要改写已推送的共享历史：

```powershell
git fetch origin
git switch feature/dev-03-domain-model
git merge origin/main
```

无冲突时重新运行 `.\mvnw.cmd clean verify`，然后 `git push` 更新 PR。发生冲突时用 `git status` 查看冲突文件，逐个理解两边意图后编辑解决；不要整文件选择 `ours` 或 `theirs`。完成编辑后保存文件、删除 Git 冲突标记，再暂存解决的文件、提交并推送，然后检查 PR 差异。

### 3.7 合并 PR

作者以外的维护者或团队约定的合并人确认以下事项后，在 GitHub PR 页面合并：

- 至少一位非作者成员已批准，阻塞意见已处理。
- 代码/构建变更的 `clean verify` 成功；UI 变更有人工验收记录。
- PR 的任务、实现、测试和文档一致，无敏感信息或生成文件。
- 已检查与最新 `main` 的冲突。

小型任务优先使用 **Squash and merge**，合并标题遵循提交格式。合并后将开发任务跟踪表中的该行更新为“已合并”，并按开发文档检查 DEV/EXT 完成条件。不要因单个 PR 合并就修改长期角色分工表。

### 3.8 合并后同步和清理

合并后每位成员同步本地 `main`。只有分支所有者清理自己的已完成分支：

```powershell
git switch main
git pull --ff-only origin main
git fetch --prune
git branch -d feature/dev-03-domain-model
```

GitHub 可能已自动删除远端分支；上面命令只删除本地分支。不要删除他人仍在使用的分支。下一项任务从更新后的 `main` 再创建新分支。

### 3.9 流程速览

```text
认领任务 -> 更新 main -> 创建任务分支 -> 修改代码/测试/文档 -> 本地验证
-> 提交并推送 -> 创建 PR -> 非作者评审 -> 按意见修改并复查
-> 同步 main、解决冲突 -> 合并 PR -> 更新关联任务记录并清理分支
```

## 4. 提交消息

采用本项目的 Conventional Commits 风格子集，不要求安装工具或自动生成版本号：

```text
type(scope): 中文或英文简要说明

说明修改原因、重要行为变化及兼容性影响（可选）

Refs: DEV-04
```

标题必须使用下表类型；scope 可省略，多模块修改不必堆砌多个 scope。标题简洁、说清结果，建议不超过 72 个字符，不以句号结尾。不允许 update、修改、提交、final、修一下等无法说明目的的标题。

| type | 用途 |
|---|---|
| feat | 新增用户能力或业务能力 |
| fix | 修复缺陷 |
| refactor | 保持外部行为的结构调整 |
| test | 新增或修改测试 |
| docs | 文档变更 |
| style | 仅格式、空白、import 等，不改变行为；界面外观变化不自动归为 style |
| build | 构建脚本、依赖、打包配置 |
| ci | 自动化流水线，实际引入后再使用 |
| chore | 其他维护，如忽略规则、编辑器配置 |
| revert | 回退已有变更，正文写明原提交与原因 |

推荐 scope：domain、application、storage、import、statistics、ui、bootstrap、deps、docs、repo。

示例：

```text
feat(storage): 新增账本快照备份写入
fix(statistics): 修复跨年周日期分桶
test(domain): 补充金额溢出边界用例
build(deps): 固定 Jackson 依赖版本
chore(repo): 完善本地数据忽略规则
docs: 补充团队开发与提交规范
```

关联开发任务使用 Refs: DEV-xx / EXT-xx；只有确实完成并通过验收才写“完成”，不把部分初始化说成关闭整个任务。需要关闭托管平台议题时，先确认真实议题编号，不把开发文档任务号当作远端 Issue 编号。

破坏兼容的接口或数据变更在标题添加 !，例如 feat(storage)!: 升级账本协议；正文必须包含 BREAKING CHANGE:、影响范围和迁移/恢复方案。不存在生产数据时也要说明这一前提，不能忽略协议差异。

## 5. 提交粒度与暂存

- 一次提交只表达一个逻辑目标，允许同时包含该目标的代码、测试和文档；不要机械按文件拆提交。
- 不混入无关重构、全仓库格式化、生成文件或本机配置。依赖升级和功能开发尽可能分开。
- 必须检查未暂存和已暂存差异。git diff 默认不显示未跟踪文件内容，新增文件也必须打开或暂存后审查。
- 优先按路径或 git add -p 暂存；不要未经检查直接 git add .。禁止把别人的已暂存内容包含进自己的提交。
- .gitignore 不会自动清理已跟踪文件；如发现敏感内容已被跟踪，停止提交并通知维护者。密钥泄露须先撤销/轮换，不认为删除文件就消除了历史泄露。

提交前检查示例：

```powershell
git status --short
git diff
git diff --check
.\mvnw.cmd clean verify
git add -- src/main/java/com/starflow/bootstrap/AppPaths.java
git diff --cached --stat
git diff --cached
git diff --cached --check
git commit -m "fix(bootstrap): 校验数据目录参数"
```

示例文件和消息需替换为实际任务，不要只暂存示例文件而遗漏测试、调用方或文档。纯文档变更可跳过 Java 构建，但应检查链接与说明；执行失败必须先处理，不能继续提交并报告成功。

## 6. 评审与合并规则

- 使用 [变更评审模板](templates/change-request.md)，写明任务、原因、范围、兼容性、实际验证和未完成项。
- 至少一位非作者成员评审；跨模块变更请受影响模块维护者一起检查。A/B/C 具体互审方向见 [协作说明](collaboration.md)。
- 代码/构建变更要求 clean verify 成功；UI 变更还需人工操作证据。不能用跳过测试或“应该没问题”替代验证。
- 合并前基于最新 main 检查冲突和适用验证；阻塞意见未解决、测试失败或敏感数据未清理时不合并。
- 小型任务默认使用 GitHub 的 **Squash and merge**，合并标题遵守提交格式；需要保留独立回退步骤时，先由团队讨论其他合并方式。
- 合并后同步本地 main；确认工作无遗漏再由分支所有者清理已完成分支，不删除他人的活跃分支。

建议维护者在实际托管平台上启用 main 禁止强推、至少一人审批和构建检查。当前未配置远端保护或 CI，不能声称这些规则已由服务器强制执行。

## 7. 可选提交模板

仓库提供 [commit-message.txt](templates/commit-message.txt)。若本人希望 git commit 打开模板，可在仓库根目录主动执行：

```powershell
git config --local commit.template docs/templates/commit-message.txt
```

此配置只作用当前克隆，不修改全局 Git。git commit -m 不会使用模板；模板也不负责校验消息。取消前先确认该配置仍由本人设置，再使用 git config --local --unset commit.template。

提交模板是可选的个人便利设置，不影响团队分支和 PR 流程；团队不要求成员修改全局 Git 配置。
