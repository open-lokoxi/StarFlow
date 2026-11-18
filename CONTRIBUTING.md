# StarFlow 开发与贡献规范

本文是团队开发入口。适用于三位成员及辅助开发工具；业务行为以开发规格和决策记录为准，不能用编码便利代替需求确认。

## 新成员从克隆到开工

1. 接受 GitHub 仓库成员邀请，安装 Git for Windows 和 JDK 21；按 [README 新成员首次准备](README.md#新成员首次准备)配置 `JAVA_HOME` 并验证 Java。
2. 直接克隆团队仓库，不要 fork：`git clone https://github.com/open-lokoxi/StarFlow.git`。进入克隆目录后运行 `.\mvnw.cmd clean verify`；首次构建需要联网下载 Maven 和依赖。
3. 在[初始化分工表](docs/collaboration.md)登记 GitHub 用户名和长期角色；每个具体开发任务另在[开发任务跟踪表](docs/collaboration.md#开发任务跟踪表)登记负责人、协作者、分支、PR、互审人和状态。
4. 按 [Git 协作步骤](docs/git-workflow.md)从最新 `main` 创建一个短期任务分支，在自己的分支提交并推送，再通过 Pull Request 请求评审和合并。

仓库成员具有直接读写权限只代表可以访问和推送分支，不代表应直接推送 `main`。本团队约定所有任务通过 Pull Request 合并；当前远端是否启用了分支保护或必需审批尚未核实，成员需按团队流程自律。

## 阅读顺序

1. [README](README.md)：新成员环境、构建、运行与当前能力。
2. [开发规范](docs/development-standards.md)：编码、分层、线程、数据及测试规则。
3. [Git 协作与提交规范](docs/git-workflow.md)：分支、提交、评审与合并。
4. [分工说明](docs/collaboration.md)：A/B/C 职责及共享文件交接。
5. [开发规格](docs/development.md)与[决策记录](docs/decisions.md)：已确认需求、接口草案和未完成项。

“必须/禁止”是本项目协作约束，“建议”允许说明理由后调整。它们目前通过人工评审执行，不代表已配置远端分支保护或自动检查。

## 每个任务的工作流程

1. 认领一个 DEV/EXT 任务或明确的小问题，记录目标、负责人、修改范围和验收方式。
2. 先确认需求与依赖；涉及共享模型、DTO、JSON、仓储端口或跨模块行为时，先与调用方对齐。
3. 从 main 创建短期任务分支，修改与任务相关的文件，不顺手批量重命名或全仓库格式化。
4. 完成代码、必要测试与文档，再检查待提交差异；提交不得包含真实账本、密钥或本机缓存。
5. 使用约定格式提交，按[变更评审模板](docs/templates/change-request.md)写明影响和验证结果，请至少另一名成员评审。
6. 评审通过、验证完成后再合入 main；合并不等于整个 DEV 任务完成，仍须满足开发文档中的完成条件。

当前成员对应的 A/B/C 由组内通过 PR 在[初始化分工表](docs/collaboration.md)中登记。每个具体开发任务在独立的开发任务跟踪表中维护，不把短期分支或任务进度填入角色表。初始化阶段已经存在的本地修改和暂存内容必须先由所有者检查，不得为满足流程擅自重置、取消暂存或覆盖。

## 最小交付清单

- 单一明确目标，提交说明能够解释为什么修改。
- 没有违反分层、EDT、金额精度及保存事务约束。
- 新增或修复的核心逻辑有正常、边界、失败场景测试。
- 代码/构建变更通过 Maven Wrapper clean verify；纯文档变更检查链接、命令和差异即可。
- UI 变更附人工操作结果和必要截图；未验证的行为明确写出。
- 规则、字段、命令或支持范围变化已经同步文档和调用方。
- 另一位成员完成评审；未通过检查或存在阻塞问题时不合并。

## 本次提供的工具

- .editorconfig：统一字符编码、换行和缩进；Java/XML 四空格，JSON/YAML 两空格。
- .gitattributes：统一 Git 换行策略，Windows 批处理保留 CRLF。
- docs/templates/commit-message.txt：可选提交模板，不会自动修改本地 Git 配置。
- docs/templates/change-request.md：平台无关评审模板，可复制到 Pull Request / Merge Request 或团队评审记录。

本项目尚未安装格式化器、提交消息校验钩子、自动 CI 或远端保护规则。不要把规范要求写成自动化已落地；如要引入这些工具，另行确认成本、平台与权限。
