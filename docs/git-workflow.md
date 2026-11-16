# Git 协作与提交规范

采用 main + 短期任务分支的轻量流程，不额外建立长期 develop 或每个人永久持有的个人分支。当前本地分支为 main；远端默认分支与保护设置尚未核实，首次发布时由仓库维护者确认，不擅自修改远端。

## 1. 分支规范

main 保持可构建、可测试、可演示。初始化落库由维护者统一整理；后续日常修改通过任务分支评审合并，不直接向 main 推送业务改动。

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

示例流程（仅是命令参考，不代表本次已经执行）：

```powershell
git status --short
git switch main
git pull --ff-only origin main
git switch -c feature/dev-04-json-storage
```

以上命令要求 main 和 origin/main 已存在，并且工作区/暂存区已由本人处理干净。如果是尚未创建首个提交的初始化仓库，先由维护者检查并完成初始化，不机械执行切换或拉取。不要为了切分支擅自丢弃、stash 或覆盖他人的未提交内容。

## 2. 共享文件与同步

- 认领时记录负责人、主写入目录、依赖接口和验收标准；修改共享实体、DTO、pom.xml、决策记录前先通知其他成员。
- 不把“由谁维护”理解为只有那个人能改；跨职责变更必须找对应成员互审。
- 私有且无人依赖的分支可以 rebase；多人共用或被别人依赖的分支优先 merge 同步，避免改写公共历史。
- 不强推 main。任务分支确需重写远端历史时，必须先通知协作者并取得同意，再用 --force-with-lease；禁止盲目 --force。
- 冲突必须理解双方目的后解决，并重新检查编译、测试、协议和样例。禁止整文件选 ours/theirs 来绕过业务冲突。
- 已合入 main 的错误通过后续修复或 revert 处理，不用 reset 改写共享历史。

## 3. 提交消息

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

## 4. 提交粒度与暂存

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

## 5. 评审与合并

- 使用 [变更评审模板](templates/change-request.md)，写明任务、原因、范围、兼容性、实际验证和未完成项。
- 至少一位非作者成员评审；跨模块变更请受影响模块维护者一起检查。A/B/C 具体互审方向见 [协作说明](collaboration.md)。
- 代码/构建变更要求 clean verify 成功；UI 变更还需人工操作证据。不能用跳过测试或“应该没问题”替代验证。
- 合并前基于最新 main 检查冲突和适用验证；阻塞意见未解决、测试失败或敏感数据未清理时不合并。
- 小型任务建议 squash 为一个清晰提交，合并标题遵守提交格式；确有独立可回退步骤时可保留逻辑提交。不在本次强制某个托管平台的合并设置。
- 合并后同步本地 main；确认工作无遗漏再由分支所有者清理已完成分支，不删除他人的活跃分支。

建议维护者在实际托管平台上启用 main 禁止强推、至少一人审批和构建检查。当前未配置远端保护或 CI，不能声称这些规则已由服务器强制执行。

## 6. 可选提交模板

仓库提供 [commit-message.txt](templates/commit-message.txt)。若本人希望 git commit 打开模板，可在仓库根目录主动执行：

```powershell
git config --local commit.template docs/templates/commit-message.txt
```

此配置只作用当前克隆，不修改全局 Git。git commit -m 不会使用模板；模板也不负责校验消息。取消前先确认该配置仍由本人设置，再使用 git config --local --unset commit.template。

本次只提供文件与说明，未设置 commit.template、core.hooksPath、分支保护或提交钩子，也未创建分支、提交或推送。
