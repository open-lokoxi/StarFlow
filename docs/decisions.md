# 决策记录

更新：2026-11-28。用户已确认 JDK 21、Maven + Wrapper、Jackson、Apache Commons CSV、JUnit，并完成 DEV-07 契约决策。确认规则不等于相应功能已经实现。

## 已确认事项

| 项目 | 结论 |
|---|---|
| 产品名称与根包 | 星记 / StarFlow；com.starflow |
| 平台 | 只考虑 Windows |
| GUI | 首版 Swing/AWT；后续可引入第三方 UI 库美化，不提前绑定主题库 |
| 工程 | 当前仓库为单工程根；源码 main/test 分离，文档在 docs，根 README 提供运行方式 |
| JDK / 构建 | JDK 21；Maven 3.9.16、Wrapper 3.3.4；由 pom.xml 统一依赖和插件 |
| 依赖 | Jackson BOM 2.21.8（databind/jsr310）、Commons CSV 1.14.1、JUnit BOM 6.1.3 |
| 币种 | 人民币单币种 |
| 内置分类 | 与普通分类一样允许改名、停用、删除；不因 builtIn=true 设置保护 |
| 数据路径 | 默认 %LOCALAPPDATA%/StarFlow，允许 --data-dir=<绝对路径> 覆盖 |
| 分工与资料 | A/B/C 对应 GitHub 账号待登记；第一版线框图已提交；网页原型和脱敏账单样本待提供 |

Maven 分发包通过官方 Maven Central 获取，下载后核对 SHA-512，并将 SHA-256 固定在 Wrapper 配置。构建使用 only-script Wrapper，无需全局安装 Maven。Jackson 保留 2.x 的 com.fasterxml.jackson API 系列，不混用其他主版本类型。具体版本以 pom.xml 为准，不使用浮动版本。

## 已确认业务基线

| 主题 | 规则 |
|---|---|
| 金额 | long 存分，BigDecimal 精确转换；普通十进制最多两位小数，拒绝零/负数/科学计数法；单笔上限 9,000,000,000,000 分 |
| 日期 | 允许补记过去，首版拒绝未来日期；通过 Clock 注入当前时间 |
| 时间精度 | timePrecision=DATE/SECOND；缺失时间写所选日期零点并标 DATE，精确时间标 SECOND；不把未知时间与真实零点混为一谈 |
| 本地时间 | LocalDate/LocalDateTime，本地时间精度到秒；当前不设计跨时区换算 |
| 首屏 | 记一笔；统计默认 MONTH、日历默认 EXPENSE |
| 周规则 | 周一到周日；月视图周桶只取本月交集 |
| 筛选 | 同组多标签 OR，不同维度 AND；日历跨周期点击保持模式并移动锚点 |
| 保存 | 每次业务修改即时保存；同一数据目录单实例可写，所有修改串行提交 |
| 草稿 | 同一数据目录最多一份未提交草稿，物理文件为 `draft.json`，与 `data.json`、备份及账本 revision 完全分离；不自动保存。退出应用或离开新增账单流程且存在草稿/当前输入时询问“是否保存草稿”，按钮仅为“保存”“不保存”；保存成功后继续原操作，不保存则先删除草稿再继续；关闭弹窗等同取消退出/返回且不改草稿。保存/删除失败阻止离开并保留输入。下次进入记一笔时恢复已明确保存的草稿；账单新增成功后清理草稿 |
| 分类删除 | 所有删除都要求显式确认；无引用直接删除；有引用时收入/支出引用分别迁移到对应默认分类，用户可改选启用且兼容的替代项；迁移与删除一次原子提交，不删除账单 |
| BOTH 类别迁移 | 删除被引用分类时按账单类型分别使用收入默认分类和支出默认分类；也可分别改选启用且兼容的替代项；不允许迁移到自身，默认项非法时先修改默认设置 |
| 默认分类 | 首次初始化创建一个 BOTH“默认分类”，收入/支出默认字段都指向它；两项分别必须启用且类型兼容、可为同一项；默认项禁止停用/删除；切换不迁移历史账单；重启不补回用户删除的非默认内置分类 |
| 停用分类/标签 | 默认分类禁止停用；普通项不供新选择；编辑旧账单可保留原停用分类/标签，改选分类或新增标签必须启用；停用项产生全局失效引用提醒，可进入专用清理页逐笔或批量处理 |
| 标签删除 | 所有删除都要求显式确认；显示引用数量和受影响账单；原子清除所有引用并删除标签，不删除账单；acceptedRows 不回溯 |
| 导入重复 | 标记疑似重复并默认不选中，允许用户明确保留 |
| 导入取消 | 解析/映射/预览可取消；COMMITTING 等待结果，不取消正在进行的磁盘提交 |
| 不确定格式 | 样本到位后确定具体支持范围；退款、转账等不明确语义必须询问，不猜测入账 |

开发文档中字段长度、枚举和默认分类沿用既定开发基线。JSON 样例已增加 timePrecision；当前尚无真实账本，不需要对既有生产数据迁移，因此 schemaVersion 保持 1。之后若有真实数据，破坏兼容的变更必须设计迁移。

## 当前实现事实

2026-11-19 DEV-05 补充：应用层采用 sealed `Result<T>`（Success/Failure）表达业务结果，Failure 保留错误码、字段错误、可选行列定位和技术原因。`SnapshotStore` 持有当前已提交快照，读取不经过写门禁；`CommitCoordinator` 在非阻塞单事务门禁内执行“基于最新快照构建候选 → 完整校验 → 保存 → 安装快照 → revision + 1 → 同步通知”。重复提交返回 BUSY，不排队等待；保存失败时旧快照引用、数据和 revision 不变。`commitSettings(UnaryOperator<Settings>)` 在门禁内基于最新快照重放偏好变更，避免旧偏好覆盖较新的账单提交。监听器失败随成功结果返回，不把已写盘提交误报为失败。

2026-11-23 DEV-07 契约冻结，2026-11-28 完成成员 A 实现：账单新增使用稳定 `submissionId` 做幂等；相同 ID 且业务输入相同返回已有账单视为成功，内容不同返回 `SUBMISSION_CONFLICT`。编辑/删除/元数据和批量引用修改携带 `baseRevision`，快照变化返回 `STALE_SNAPSHOT`。`CreateBillCommand`/`UpdateBillCommand` 金额使用 long 分，时间使用 LocalDate + 可选 LocalTime + TimePrecision。`CommandSuccess<T>` 携带 value、revision、committed 和通知失败 warnings；监听器失败不改变已提交事实。

2026-11-23 DEV-07 契约边界补充：只有新增使用 `draft.json`，编辑不使用草稿；编辑离开只提示放弃修改/取消。分类和标签移除 sortOrder，统一按 Locale.CHINA Collator 名称排序，名称相同按 UUID 稳定排序。所有账单必填唯一 submissionId；schemaVersion 保持 1，当前不计真实生产数据兼容，但实体与 JSON 已移除 sortOrder、加入 submissionId 和默认分类字段，旧开发期文件不兼容。`MetadataUsageService` 提供分类/标签引用摘要和停用引用报告；清理批量最多 500 笔，每条带必填 categoryId 与完整 tagIds，整批一次提交。

2026-11-21 DEV-09 补充：统计采用 `domain.statistics` 的分桶与日聚合值对象、`application.statistics` 的 `StatisticsContext`/`SelectionState`/`StatisticsService`；一次 `calculate` 产出摘要、12/周/日柱桶、全年 365/366 日聚合、日历最大日值、选区列表和日占比。金额聚合使用 long 与 `Math.addExact`；日占比保存分子/分母，分母 0 返回 0.0，领域层不截断；非法选区显式报错。统计依赖 DEV-08 的 `QueryService`，未接入 UI；柱图/日历绘制与点击命中分别属于 DEV-10、DEV-11。

2026-11-19 A 阶段补充：DEV-02 的默认配置、Clock 注入和内存装配已完成；DEV-03 的六实体、枚举、领域校验、UUID 索引与引用完整性已冻结。默认分类只在首次初始化工厂中创建，不生成模拟账单。实体使用 `DomainValidationException` 表示字段或领域约束失败，应用层后续统一转换为 `Result`。

- 已建立 Maven 工程、官方 Wrapper、固定依赖和插件、JDK 21 / Maven 版本检查。
- 已有 Swing 三项主导航、记一笔表单、主题入口和应用层 `DefaultEntryService`；本阶段只记录该服务到 `BillService` 的应用层连接。
- AppPaths 已实现默认与显式路径解析、规范化和非法参数检查。启动会加载有效 `data.json`，仅在主文件、备份、账本 tmp 和 recovery 证据均不存在时首次初始化并立即保存；损坏、读取状态不明或残留证据会阻止启动。草稿服务仍独立读写唯一 `draft.json`。
- Money 已实现人民币转分和固定两位格式化；TimePrecision 已声明 DATE/SECOND。
- JUnit 覆盖路径、金额、完整实体校验、账本 JSON、独立草稿生命周期，以及 DEV-07 新增/幂等/冲突/删除/引用迁移/标签清理/停用提醒/重启加载/损坏保护。
- 六实体、Result、快照提交协调器、账本仓储端口及 JSON 实现已存在；DEV-07-A 的账单/元数据/引用摘要服务、幂等提交和最小启动加载已实现；DEV-08 查询契约与 DEV-09 分桶/统计服务已落地，均待评审。
- 记一笔草稿由独立 `EntryDraft` 值对象、应用层 `EntryDraftService` 和 `EntryDraftStore` 管理；Swing 页面不直接访问文件实现。草稿文件读写在后台执行，操作结束后回到 EDT 更新页面。退出/离开提示为“是否保存草稿”，仅有“保存”“不保存”两个选项；关窗取消对话框等同取消退出。账单提交与单独草稿文件清理不是跨文件原子事务；DEV-07 已用持久化 submissionId 处理提交成功与草稿删除之间异常退出后的幂等风险。
- 构建产物为主 JAR + lib 目录，目标机仍需 Java 21；不是带运行时的 Windows 安装包。

## 工程边界

应用以 Swing 视图 + Presenter + 应用服务分层。普通构造器注入，不引入 DI/事件总线框架。后续耗时 IO、统计和导入放后台线程，完成后回到 EDT 更新视图。图表采用 Swing 自绘组件的开发方向，计算逻辑独立于绘制；后续第三方主题不能渗透到领域和应用层。

当前参数只接受绝对目录，避免启动工作目录影响账本位置；未知、重复和空参数明确报错，不猜测用户输入。此规则与示例已写入 README。

## 仍需提供或另行决定

- A/B/C 初始角色对应的 GitHub 账号。
- 后续网页原型。
- 脱敏微信/支付宝样本及特殊交易的明确语义。
- 后续主题库、AI 功能、Excel 扩展和 Windows 安装包形式；未在本轮承诺。

## 变更规则

业务基线已确认，不再反复询问已确认项目。共享 Java 接口仍需团队评审，不能将文档示意签名当作已存在的代码。修改字段或规则时同步模型、DTO、JSON 样例和测试；实际验证结果记录在 development.md 第 13.3 节，不以“构建通过”代替业务验收。
