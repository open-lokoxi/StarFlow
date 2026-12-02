# 星记开发文档

> 更新：2026-12-01
>
> 项目目录：仓库根目录 `StarFlow/`
>
> 用途：指导三人小组实现 Java 桌面应用，包括工程结构、模块边界、接口、算法、数据协议、联调和交付。
>
> 当前状态：DEV-01 至 DEV-07 已完成；整改 G0–G4、G5 状态契约、G6-A 导入原子提交与 G7 单实例锁/启动恢复已合入 `feature/remediation-v12`。FlatLaf 壳层、查询统计、图表组件、右栏概览和生命周期已有自动测试；B 的账单页完整接线、C 的 CSV 解析/预览、导入 UI、页面级焦点与双尺寸 GUI 人工验收仍未完成。第一版线框图、UI 规格和 Web 高保真原型均已提交，脱敏导入样本待提供。

本文是实际开发依据，不是课程报告模板。这里不安排报告排版、插图占位或作业要求映射，也不把设计方案写成已经实现的功能。

工程与业务基线已经用户确认：JDK 21、Swing/AWT、Windows、StarFlow、com.starflow、Maven + Wrapper、Jackson、Apache Commons CSV、JUnit，以及第 2.2 节业务规则。规则确认不等于功能已实现；实际进度见第 13.5、17 节，[决策记录](decisions.md) 区分当前能力与后续事项。视觉、页面布局和交互细化以 [UI 与交互设计规格](design/starflow-ui-spec.md) 为准；本文保留业务行为、接口、数据与验收约束。

## 1. 开发目标与版本范围

### 1.1 要交付的应用

星记是单用户、本地使用的 Java 记账应用。用户可以手动记账、整理分类和独立标签、导入账单，并通过柱状图、全年日历热力图和账单列表联动查看收支。

正式应用使用 Swing/AWT；所有长期数据存放在本地文件，不使用外部数据库。网页只作为视觉和交互参考，不作为正式实现。中文名为“星记”，英文名为 StarFlow，Java 根包为 com.starflow。

### 1.2 确定的产品结构

- 主侧边栏仅包含：**记一笔、账单详细、导入账单**。
- 分类与标签管理从“记一笔”或失效引用横幅打开居中管理弹层，不切走主页面；分类与标签是独立实体。只允许一份未提交的记账草稿，用户明确选择保存后写入数据目录下独立的 `draft.json`；不自动保存、不属于账单，应用重新启动后进入记一笔时恢复。
- 每笔账单选择一个分类，可以选择零个或多个标签；标签可以跨分类使用。
- 账单详细中，上方是周期与筛选，中部是柱状图和全年日历，下方是明细列表。
- 年度柱状图按月、月度按周、周度按日；右侧日历始终显示全年。
- 点击柱子，高亮日历对应区间并筛选列表；点击某日，在对应柱内按当天金额占比高亮，并筛选日明细。
- 侧边栏底部预留 AI 建议区域。功能没有确定，第一版不接入模型、不上传账单、不虚构建议内容。
- 视觉参考现代博客风格：适度圆角、简洁配色、留白，不依赖复杂动画。
- 全局窗口包含左侧三项主导航、Windows 风格顶部栏和记一笔页标题区 AI 自然语言输入；记一笔页使用内容区双栏，右侧上下文栏含本月概览、月度趋势和最近账单。最近账单只读并提供查看/编辑跳转，不直接删除。
- 页面框架、视觉 token、组件状态、键盘交互和回退方案见 [UI 与交互设计规格](design/starflow-ui-spec.md)。

### 1.3 版本拆分

| 版本 | 实现内容 | 可以验收的结果 |
|---|---|---|
| V0.1 数据闭环 | 工程启动、模型、JSON、安全读写、手动新增 | 新增一笔后重启仍存在；保存失败不丢草稿 |
| V0.2 记账闭环 | 编辑删除、分类标签、查询、草稿和导航 | 所有日常记账操作可用，关联数据保持合法 |
| V0.3 统计闭环 | 年月周分桶、全年日历、三区域联动 | 筛选与金额一致，边界日期正确 |
| V0.4 导入闭环 | 约定 CSV、预览、校验、重复候选、批次 | 导入可预览、可取消、整批提交且可追溯 |
| V1.0 交付版 | 异常恢复、退出处理、打包、完整验收 | 在另一台符合环境要求的机器上完成演示 |
| 后续扩展 | 更多平台格式、Excel、映射模板、AI | 依据实际时间和依赖许可单独排期 |

微信/支付宝账单是目标导入来源，但支持范围必须具体到样本格式。Excel 是保留的目标功能，未完成前明确标注不支持，不能仅允许选择 `.xlsx` 就算实现。

暂不实现登录、多用户、云同步、账户余额、预算、借贷、自动获取支付平台交易。退款、转账和交易关闭等特殊记录在格式规则未确认前转入人工处理，不强行计入普通收支。

## 2. 开工前的工程决策

### 2.1 已确认的工程环境

| 项目 | 当前状态 | 开发行动 |
|---|---|---|
| GUI | 已确认 Swing/AWT，后续可引入第三方 UI 库 | 首版不引入第三方 UI 依赖，主题入口集中管理 |
| 平台与命名 | 已确认 Windows、StarFlow、com.starflow | 不增加其他平台适配或使用旧 StarJi 名称 |
| JDK | 已确认 JDK 21 | Maven 检查 JDK 21；允许使用 record 等标准特性 |
| 构建 | Maven 3.9.16 + Wrapper 3.3.4 | 单工程，依赖与插件由根 pom.xml 统一 |
| JSON 库 | Jackson BOM 2.21.8，databind/jsr310 | 禁止普通 toString 作为协议；DEV-04 已完成严格编解码和文件仓储 |
| CSV/Excel 库 | Commons CSV 1.14.1；Excel 后续再议 | 样本提供后确定平台适配，不猜测格式 |
| 测试 | JUnit BOM 6.1.3 | 已有路径与金额测试；GUI 不在 headless 单测中验收 |
| 图表实现 | 以 Swing 自绘组件实现 | 统计逻辑独立，支持点击命中、柱内局部高亮及全年日期格 |

### 2.2 本文采用的开发基线

用户已接受以下业务规则，作为首版开发基线；后续变更必须同步模型、服务、协议与测试。默认分类、字段长度和金额上限沿用本文规定。

| 主题 | 基线 |
|---|---|
| 金额 | 单币种人民币；long 保存分，输入最多两位小数 |
| 时间 | LocalDate/LocalDateTime；本地时间；JSON 精度到秒；timePrecision=DATE/SECOND 区分缺失时间与真实零点 |
| 首屏 | 记一笔；统计初始 MONTH、日历 EXPENSE |
| 周规则 | 周一到周日；月模式的周与本月取交集 |
| 标签筛选 | 多选 OR，任一命中即可 |
| 日历跨周期点击 | 保持年/月/周模式，将锚点移动到点击日期 |
| 未来日期 | 第一版拒绝未来账单，未来日历格不可选 |
| 时间未填写 | 存所选发生日期的 00:00:00 并标记 DATE，不改成录入当天；精确时间标记 SECOND |
| 保存 | 每次业务变更即保存；退出等待待完成写入 |
| 写并发 | 同一时刻只允许一个修改事务；单实例可写 |
| 草稿 | 同一数据目录最多一份，明确保存到 `draft.json`；不自动保存、不属于账本。启动后进入记一笔时恢复。离开新增账单流程或退出且存在当前输入/已保存草稿时询问“是否保存草稿”，仅显示“保存”“不保存”；保存后继续原操作，不保存先清理草稿再继续；关闭弹窗则取消原操作并保留输入/草稿。新增账单成功后清理草稿 |
| 分类删除 | 内置与普通分类均可改名、停用、删除；有引用时先指定启用且兼容的替代分类，原子迁移引用并删除，不删除账单 |
| 标签删除 | 明确确认后，原子删除标签及所有账单引用 |
| 导入重复 | 默认跳过疑似重复，允许用户明确保留 |
| 导入取消 | 预览/解析阶段可取消；COMMITTING 等待结果，不取消磁盘提交 |

发生基线变更时，先修改本文件对应规则，再同步修改接口、测试和调用代码。不要让三位成员分别采用不同口径。

## 3. 现有原型怎样复用

第一版线框图已提交至[线框图目录](design/wireframes/README.md)，Web 高保真原型已提交至[原型目录](design/frontend-prototype/README.md)，UI 与交互设计规格 v1.2 已定稿。现有 Swing 页面仍为整改前骨架，不代表最终布局或业务已实现。

可复用原型的页面区域、文案方向、交互样例和视觉语言，但不直接照搬 JavaScript 的数据访问和统计实现。原型数据只存在于浏览器运行内存；仅侧栏折叠和导入 AI 开关使用 localStorage 演示，正式 Java 启动时不自动生成模拟交易。

以下是原型尚不能作为 Java 实现证据的差异，右列为 Java 整改审查清单：

| 原型差异 | Java 实现要求 |
|---|---|
| Web 原型中的数据只在浏览器内存，正式持久化由 Java 负责 | 以 `CommitCoordinator` 和仓储提交成功作为唯一成功信号 |
| Web 顶部“收支结余”会受收/支单选筛选影响而塌缩 | `outerSummary` 与 `buckets` 使用 `query.withoutTypes()`，仅日历/列表使用完整 `query` |
| Web 未选择图表时列表语义需与 Java 周期一致 | 默认列表限定当前统计周期，不展示全历史 |
| 原型统计只用于交互演示 | 正式 Java 由同一 `StatisticsView` 驱动图表、筛选与列表，UI 不另算 |
| 原型金额展示用于展示，不构成持久化协议 | 表单、明细和提示固定两位小数，持久化使用 long 分 |
| 原型分类/标签仅为交互示例 | 完整实现编辑、停用、引用约束和弹层管理 |
| 原型 CSV/AI 行为为确定性演示 | Java 使用严格适配器、文件内/库内重复检测，AI 不可用自动回退 |
| 原型明确不支持 Excel | 选入 `.xls`/`.xlsx` 在阶段 1 拦截，不宣称支持 |

本文件中业务接口和完整模块仍为拟实现内容，实际进度见第 17 节。外部原型不计为 Java 模块完成。

## 4. 工程目录与模块边界

### 4.1 当前工程布局与目标包结构

直接使用当前 StarFlow 仓库根目录，不嵌套子工程。根 pom.xml 是构建配置唯一来源，Wrapper 固定 Maven，源码按 main/test 分离。目录中已有入口、导航、路径、金额、领域模型、JSON 文件仓储和提交协调器；DEV-07-A 的账单与元数据业务、存储迁移和最小启动接线已实现。

```text
StarFlow/
├─ README.md
├─ pom.xml
├─ mvnw / mvnw.cmd
├─ .mvn/wrapper/maven-wrapper.properties
├─ .gitignore
├─ StarFlow.iml                            # 当前 IDEA 工程配置
├─ docs/
│  ├─ development.md                       # 规格与进度
│  ├─ decisions.md                         # 已确认项、建议与未决项
│  ├─ collaboration.md                     # 推荐分工与协作边界
│  ├─ import-formats.md                    # 导入能力与样本要求
│  ├─ design/
│  │  ├─ wireframes/                       # 已提交第一版线框图
│  │  ├─ starflow-ui-spec.md                # UI 与交互设计规格（已定稿）
│  │  └─ frontend-prototype/               # 已提交 Web 高保真交互原型
│  └─ import-samples/                      # 用户提供的脱敏样本，默认不提交
└─ src/
   ├─ main/
   │  ├─ java/com/starflow/
   │  │  ├─ App.java                       # Swing 启动入口
   │  │  ├─ bootstrap/                     # 已有 AppPaths，后续补锁与生命周期
   │  │  ├─ domain/                        # 已有 Money、TimePrecision，后续模型与统计
   │  │  ├─ application/                   # 后续服务、端口、命令与 DTO
   │  │  ├─ infrastructure/                # 后续 JSON 仓储与导入适配器
   │  │  └─ ui/
   │  │     ├─ StarFlowWindow.java          # 三导航占位窗口
   │  │     └─ theme/                      # 集中主题入口，暂用系统外观
   │  └─ resources/                        # 只放应用资源，不放运行账本
   └─ test/
      ├─ java/com/starflow/                # JUnit 路径、金额测试
      └─ resources/                       # 仅允许虚构测试夹具
```

生产数据默认目录为 `%LOCALAPPDATA%/StarFlow/`，使用 `--data-dir=<绝对路径>` 覆盖。AppPaths 已实现路径解析、规范化和参数校验，不依赖 cwd；当前不创建目录、不读写账本、不获取锁。运行数据不得放在 resources、JAR 或源码目录。

每个数据目录最多存一份用户明确保存的记一笔草稿，位于独立 `draft.json`，以同目录临时文件校验后原子替换；草稿不写入 `data.json`、备份或账本 revision，也不表示一笔真实账单。输入过程中不自动保存；异常退出只能恢复上一次明确保存的版本，之后尚未明确保存的改动可能丢失。启动后进入记一笔时异步读取并恢复草稿。读取失败须提示并保留待处理状态，不能静默忽略。退出应用或离开新增账单流程时，若当前有未完成输入或存在已保存草稿，显示标题“是否保存草稿”、按钮“保存”“不保存”；保存后继续用户原本的退出/返回，不保存则先删除 `draft.json` 再继续，关窗/取消弹窗则取消原操作且不删除草稿。保存或清理失败均留在原页面并提示。成功新增账单后清理草稿；若账单已提交但清理失败，页面禁止再次提交，提供重试清理。

### 4.2 模块依赖

```text
UI -> Application -> Domain
          |
          v
     Repository / Importer 接口
          ^
          |
     Infrastructure 实现

App/bootstrap 负责将接口与实现装配起来。
```

Domain 不导入 Swing/AWT、文件系统或 JSON 库。Application 不知道按钮、表格、画布。仓储/导入端口归 Application，Infrastructure 实现端口；UI 不直接读写 data.json，不自行计算另一套统计总额。Infrastructure 不弹窗，由上层决定如何展示错误。

第一版采用普通构造器注入即可，不需要依赖注入框架、事件总线框架或复杂插件系统。

Swing 窗口在 EDT 上创建；文件 IO、导入和耗时统计经 `BackgroundTaskExecutor` 执行，完成后回到 EDT 更新控件。外观初始化集中在 `ui.theme.ThemeManager`，使用 FlatLaf 与 flatlaf-extras，但不把主题库类型泄漏到领域和应用层。记一笔页面通过应用层草稿服务访问独立草稿存储；窗口采用受控退出：草稿/账单操作中关闭等待当前操作结束，有未完成输入或已持久化草稿时按第 11 节确认，不能直接结束进程。

### 4.3 模块职责

| 模块 | 负责 | 不负责 |
|---|---|---|
| BillService | 新增、编辑、删除及业务校验 | UI 格式和 JSON 拼装 |
| MetadataService | 分类/标签修改、引用处理 | 图表绘制 |
| QueryService | 公共筛选、排序、列表 DTO | 文件持久化 |
| StatisticsService | 范围、分桶、每日值、选中占比 | 控件状态 |
| ImportService | 预览、行校验、重复候选、批量提交 | 直接更改页面表格 |
| CommitCoordinator | 串行化提交、仓储保存、替换内存快照 | 业务规则的复制实现 |
| JsonDataRepository | 加载、安全保存、备份和恢复 | 判断按钮是否启用 |
| Presenter | 将事件转为命令，生成页面状态 | 修改持久化实体内部集合 |

## 5. 对象模型与存储协议

### 5.1 六个核心实体

根对象 AppData 包含 Bill、Category、Tag、ImportBatch 集合和一份 Settings。所有关联使用 UUID，禁止用名称、数组下标或“第几个分类”关联账单。

```mermaid
classDiagram
    class AppData {
        int schemaVersion
        LocalDateTime savedAt
        List~Bill~ bills
        List~Category~ categories
        List~Tag~ tags
        List~ImportBatch~ importBatches
        Settings settings
    }
    class Bill {
        UUID id
        long amountCent
        BillType type
        LocalDateTime occurredAt
        String merchantOrPurpose
        UUID categoryId
        List~UUID~ tagIds
        UUID importBatchId
    }
    class Category {
        UUID id
        String name
        CategoryScope scope
        boolean enabled
    }
    class Tag {
        UUID id
        String name
        boolean enabled
    }
    class ImportBatch {
        UUID id
        BillSource platform
        int acceptedRows
        ImportStatus status
    }
    class Settings {
        ViewMode lastViewMode
        LocalDate lastSelectedDate
        CalendarMetric lastCalendarMetric
    }
    AppData "1" *-- "0..*" Bill
    AppData "1" *-- "0..*" Category
    AppData "1" *-- "0..*" Tag
    AppData "1" *-- "0..*" ImportBatch
    AppData "1" *-- "1" Settings
    Category "1" <-- "0..*" Bill : categoryId
    Tag "0..*" -- "0..*" Bill : tagIds
    ImportBatch "0..1" <-- "0..*" Bill : importBatchId
```

Category 与 Bill 一对多；Tag 与 Bill 多对多，由 bill.tagIds 表达，不另建关联文件。手动账单不属于导入批次，导入账单必须属于一个批次。Category 与 Tag 没有直接关系。

### 5.2 通用约束

- JSON UTF-8，无 BOM；字段命名 lowerCamelCase，枚举大写英文。
- ID：标准 UUID 字符串、不可变、同类唯一；建议生成时全局唯一。
- 日期：`yyyy-MM-dd`；时间：`yyyy-MM-dd'T'HH:mm:ss`，使用严格解析。
- 金额：JSON 整数，Java long，单位分。输入由 BigDecimal 精确转换，禁止 double 乘 100。
- 必填字段不能缺失或为 null；数组用 []，不使用 null。
- 可选枚举/ID 用 null；备注用空字符串；标准写出格式统一，不能各模块自由选择。
- 名称去首尾空白后比较，同类名称建议忽略拉丁字母大小写唯一。标签与分类名称可相同。
- 长度按 Unicode 码点计算；金额聚合使用 Math.addExact 或等价溢出检查。
- 生产实体使用不可变对象或防御性复制；禁止将可变 List 直接暴露给页面。

### 5.3 AppData

| 字段 | Java 类型 | 必填 | 规则 |
|---|---|---|---|
| schemaVersion | int | 是 | 初始 1，表示结构版本，不是提交次数 |
| savedAt | LocalDateTime | 是 | 当前快照的保存时间 |
| bills | List<Bill> | 是 | 可以为空，元素不可 null |
| categories | List<Category> | 是 | 初始化提供收入/支出可用分类 |
| tags | List<Tag> | 是 | 可以为空 |
| importBatches | List<ImportBatch> | 是 | 仅包含实际成功提交过的批次 |
| settings | Settings | 是 | 一份全局偏好 |

### 5.4 Bill

| 字段 | Java 类型 | 必填 | 规则 |
|---|---|---|---|
| id | UUID | 是 | 唯一，编辑不变 |
| amountCent | long | 是 | 1～9,000,000,000,000 分，已确认上限；输入使用 Money.parseCent 精确转换 |
| type | BillType | 是 | INCOME / EXPENSE |
| occurredAt | LocalDateTime | 是 | 有效业务时间；日期不得晚于本机今天 |
| timePrecision | TimePrecision | 是 | DATE / SECOND；DATE 时 occurredAt 时间必须为 00:00:00，SECOND 保留精确到秒的实际时间 |
| merchantOrPurpose | String | 是 | 去首尾空白后 1～100 字符 |
| categoryId | UUID | 是 | 存在，且 scope 与 type 兼容 |
| tagIds | List<UUID> | 是 | 默认 []，有效 ID，不重复，最多 10 个 |
| paymentMethod | PaymentMethod | 否 | WECHAT / ALIPAY / BANK_CARD / CASH / OTHER |
| note | String | 否 | 默认空字符串，最多 500 字符 |
| source | BillSource | 是 | MANUAL / WECHAT / ALIPAY / OTHER |
| importBatchId | UUID | 否 | MANUAL 时为 null，其他来源时必须引用有效批次 |
| dedupKey | String | 否 | 内容候选键；使用时为 SHA-256 小写 64 位十六进制，不唯一 |
| createdAt | LocalDateTime | 是 | 首次生成时间，编辑不变 |
| updatedAt | LocalDateTime | 是 | 最后修改时间，不早于 createdAt |

source 表示账单来源，paymentMethod 表示支付方式。例如手动记录微信支付：source=MANUAL、paymentMethod=WECHAT。编辑导入账单不改变来源和批次。

注入 Clock 生成时间，便于测试；系统时钟回拨时 updatedAt 可取当前时间与 createdAt 的较大值。occurredAt 可以早于创建时间，不能用 createdAt 代替交易发生时间。

### 5.5 Category / Tag

| 字段 | 类型 | Category | Tag | 规则 |
|---|---|---|---|---|
| id | UUID | 必填 | 必填 | 唯一且不变 |
| name | String | 必填 | 必填 | 1～30 字符，各自集合内名称唯一 |
| scope | CategoryScope | 必填 | 不存在 | INCOME / EXPENSE / BOTH |
| iconKey | String | 可空 | 不存在 | 最多 40 字符，应用资源标识，不是文件路径 |
| colorHex | String | 必填 | 必填 | `#RRGGBB` |
| enabled | boolean | 必填 | 必填 | 默认 true |
| builtIn | boolean | 必填 | 不存在 | 默认 false，内置分类为 true；仅说明来源，不限制改名、停用或删除 |
| createdAt | LocalDateTime | 必填 | 必填 | 创建时间 |
| updatedAt | LocalDateTime | 必填 | 必填 | 不早于创建时间 |

Tag 不增加 categoryId。enabled=false 仍是有效实体，可以显示历史引用；它只是不能成为新账单的新选择。分类和标签不再使用 `sortOrder`：管理页与选择控件统一按 `Locale.CHINA` 中文 Collator 的名称顺序展示，名称相同时按 UUID 升序，启用和停用项处于同一序列，停用项只附状态标识。这是 DEV-07 已落地的实体与 JSON 契约；当前 schemaVersion 保持 1，不兼容旧开发期 `sortOrder` 文件。

### 5.6 ImportBatch

| 字段 | 类型 | 必填 | 规则 |
|---|---|---|---|
| id | UUID | 是 | 供 Bill.importBatchId 引用 |
| platform | BillSource | 是 | WECHAT / ALIPAY / OTHER |
| fileName | String | 是 | 1～255 字符，仅文件名，不保存绝对路径 |
| fileType | ImportFileType | 是 | 首版 CSV，实际实现后才开放 XLS/XLSX |
| importedAt | LocalDateTime | 是 | 本批次提交时间 |
| totalRows | int | 是 | 识别的业务行数量，不含表头说明行 |
| acceptedRows | int | 是 | 成功导入数量，>0 |
| duplicateRows | int | 是 | 有效行中的疑似重复数量，≥0 |
| invalidRows | int | 是 | 无效且未导入的数量，≥0 |
| skippedRows | int | 是 | 合法但未选中导入的数量，≥0 |
| status | ImportStatus | 是 | SUCCESS / PARTIAL |

约束：`totalRows = acceptedRows + invalidRows + skippedRows`。duplicateRows 是诊断子集，不加入上述等式，且不超过 acceptedRows + skippedRows。全部导入为 SUCCESS；有无效或跳过为 PARTIAL。取消、失败、零条导入不保存批次。

acceptedRows 记录当时提交数量，不随以后删除账单而减少；不应强制它始终等于现存关联账单数。

### 5.7 Settings

| 字段 | 类型 | 必填 | 规则 |
|---|---|---|---|
| lastViewMode | ViewMode | 是 | YEAR / MONTH / WEEK，初始 MONTH |
| lastSelectedDate | LocalDate | 是 | 统计锚点，初始今天 |
| lastCalendarMetric | CalendarMetric | 是 | INCOME / EXPENSE / TOTAL；`data.json` 兼容字段，全新热力图默认 TOTAL，持久化视图偏好以 `ui-preferences.json` 为准 |
| lastCategoryId | UUID | 否 | 兼容旧单值字段；新账单页多选分类恢复以 `UiPreferences.lastCategoryIds` 为准，失效 ID 清理 |
| lastTagIds | List<UUID> | 是 | 兼容字段；新账单页多选标签恢复以 `UiPreferences.lastTagIds` 为准，失效 ID 清理 |
| defaultIncomeCategoryId | UUID | 是 | 收入默认分类：存在、启用且 scope=INCOME/BOTH；不允许为空 |
| defaultExpenseCategoryId | UUID | 是 | 支出默认分类：存在、启用且 scope=EXPENSE/BOTH；不允许为空 |

首次初始化新增一个 BOTH 分类“默认分类”（builtIn=true、iconKey=inbox、colorHex=#777777），两个默认字段都指向它。两项可指向同一个 BOTH 分类。默认分类禁止停用、禁止删除；切换默认项不会迁移历史账单。设置页一次 `setDefaultCategories` 原子保存两个字段。

`data.json.settings` 的 `lastViewMode`、`lastSelectedDate`、`lastCalendarMetric`、`lastCategoryId`、`lastTagIds` 为 schemaVersion=1 兼容字段，不再作为整改后账单页偏好的唯一来源。账单页多选分类/标签、自动粒度偏好及侧栏/导入开关统一存入独立 `ui-preferences.json`，不得修改账本 revision。恢复偏好后，页面必须显示生效的筛选项，不让用户误以为账单丢失；不存在或已删除的 UUID 静默清理，仍存在但已停用的分类/标签保留。

### 5.8 运行期对象

| 对象 | 最少字段 | 用途 |
|---|---|---|
| AppSnapshot | revision、AppData、ID 索引 | 只读的已提交快照，revision 仅运行期递增 |
| EntryDraft | submissionId、表单字段、categoryId、tagIds | 只保留新增账单的未提交输入；编辑不使用草稿 |
| BillQuery | type?、categoryId?、tagIds、keyword、importBatchId? | 所有图表与明细共享公共筛选 |
| StatisticsContext | mode、anchorDate、metric、query、selection | 统一驱动联动 |
| DateRange | startInclusive、endExclusive | 所有范围都左闭右开 |
| PeriodBucket | key、range、label | 一根周期柱的时间含义 |
| DailyTotal | date、incomeCent、expenseCent | 全年每日聚合 |
| BucketTotal | bucket、incomeCent、expenseCent | 柱状聚合 |
| ImportSession | sessionId、baseRevision、rows、mapping、fileInfo | 未提交导入事务 |
| ImportRowDraft | rowNumber、rawValues、normalized、errors、duplicateReason、selected | 逐行预览和错误定位 |

不要把统计结果写回 AppData，也不要把存储对象直接作为可编辑表格行。
## 6. 服务接口与提交契约

### 6.1 接口设计

截至 2026-11-28，DEV-07 的成员 A 业务与存储实现已落地：`DefaultBillService`、`DefaultMetadataService`、`DefaultMetadataUsageService` 和 `DefaultEntryService` 已接入提交协调器；实体与 JSON 已加入 `submissionId`、默认分类字段并移除 `sortOrder`；新增账单支持相同 `submissionId` 幂等重试，编辑/删除/元数据命令校验 `baseRevision`。启动已加载或首次初始化 `data.json`，并对备份、tmp 和 recovery 残留执行保护性检查。

共享契约以代码为唯一来源：

- `com.starflow.application.bill`：`BillService`、`CreateBillCommand`、`UpdateBillCommand`、`DeleteBillCommand`、`UpdateBillReferencesCommand`。
- `com.starflow.application.metadata`：`MetadataService`、`MetadataUsageService` 及分类/标签命令、引用摘要 DTO。
- `com.starflow.application.result`：`Result<T>`、`CommandSuccess<T>` 和错误码。
- `com.starflow.application.entry`：`EntryDraft` 仅表示新增账单草稿。

```java
interface BillService {
    Result<CommandSuccess<Bill>> create(CreateBillCommand command);
    Result<CommandSuccess<Bill>> update(UpdateBillCommand command);
    Result<CommandSuccess<Void>> delete(DeleteBillCommand command);
    Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command);
}

interface MetadataService {
    Result<CommandSuccess<Category>> createCategory(CreateCategoryCommand command);
    Result<CommandSuccess<Category>> updateCategory(UpdateCategoryCommand command);
    Result<CommandSuccess<Category>> setCategoryEnabled(SetCategoryEnabledCommand command);
    Result<CommandSuccess<Void>> deleteCategory(DeleteCategoryCommand command);

    Result<CommandSuccess<Tag>> createTag(CreateTagCommand command);
    Result<CommandSuccess<Tag>> updateTag(UpdateTagCommand command);
    Result<CommandSuccess<Tag>> setTagEnabled(SetTagEnabledCommand command);
    Result<CommandSuccess<Void>> deleteTag(DeleteTagCommand command);

    Result<CommandSuccess<Settings>> setDefaultCategories(SetDefaultCategoriesCommand command);
}

interface MetadataUsageService {
    CategoryUsage categoryUsage(UUID categoryId);
    TagUsage tagUsage(UUID tagId);
    DisabledReferenceReport disabledReferenceReport();
}
```

`CommandSuccess<T>` 表示已写入磁盘并安装快照；包含 `value`、`revision`、`committed` 和通知失败 `warnings`。幂等命中时 `committed=false`，但不得误报为保存失败。`MetadataUsageService` 为只读切片，直接返回不可变报告，不包 `Result`。
`CommitCoordinator.addListener` / `removeListener` 用于生产装配窗口等长期监听器。同一监听器实例重复注册不会重复通知；监听器在提交线程同步执行，Swing 监听器必须切换到 EDT 更新界面，并在窗口销毁时注销。通知开始后新增的监听器从下一次提交开始接收事件；监听器异常不改变已提交事实，仍通过 `CommandSuccess.warnings` 返回。
生产装配由 App 注册 StarFlowWindow 提供的稳定监听器；窗口通过专用分发器异步切回 EDT，更新自身持有的最新快照并刷新当前页面提示，受控销毁时先停用分发再注销监听器，已排队但尚未执行的旧事件会被丢弃。

### 6.2 命令与幂等边界

- `CreateBillCommand` 不包含账单 ID、创建时间、来源或导入批次；手动新增由服务生成，且必须携带进入新增流程时生成并随草稿持久化的 `submissionId`。
- `UpdateBillCommand` 携带 `billId` 和 `baseRevision`，只包含可编辑业务字段，不覆盖 ID、来源、创建时间或导入批次。
- `DeleteBillCommand` 携带 `billId` 和 `baseRevision`；删除确认由账单详细页负责。
- `UpdateBillReferencesCommand` 携带 `baseRevision` 和 1～500 条引用更新；每条包含必有 `billId`、必有 `categoryId` 与完整 `tagIds`，不得重复账单，只允许修改分类/标签引用。整批一次候选、一次提交、一次通知，revision 只加 1。
- 分类/标签的更新、启停、删除和默认分类设置携带 `baseRevision`；创建不携带。
- `DeleteCategoryCommand`、`DeleteTagCommand` 必须显式 `confirmed=true`。分类删除时收入引用默认迁移到收入默认分类、支出引用默认迁移到支出默认分类；有引用且未指定替代项时使用默认项，用户可指定其他启用且类型兼容的替代项。替代项不得等于被删分类。
- `SetDefaultCategoriesCommand` 一次原子保存收入默认分类和支出默认分类；两项均非空，必须分别启用且与收入/支出兼容，可为同一个 BOTH 分类。
- 同一 `submissionId`、相同规范化业务输入：返回已有账单并视为幂等成功；内容不同：返回 `SUBMISSION_CONFLICT`，保留草稿；绝不生成第二笔账单。
- 编辑/删除/批量引用/元数据操作看到旧 revision：返回 `STALE_SNAPSHOT`，页面刷新并重新确认，不自动重放。
- 金额以 `long amountCent` 传入，UI 使用 `Money.parseCent`，服务再次校验；时间以 `LocalDate + LocalTime? + TimePrecision` 表达，服务组装 `occurredAt`。
- `CategoryInput`/`TagInput` 不包含历史时间戳；创建/更新时间由注入的 `Clock` 生成。
- 保存前必须重新检查分类、标签、默认分类和引用范围，不能只依赖 GUI 下拉框。

### 6.3 一次修改如何执行

```text
UI 创建命令
  -> 工作线程申请修改门禁
  -> 业务服务基于最新 AppSnapshot 校验并构建候选
  -> CommitCoordinator 校验完整候选
  -> repository.saveSnapshot(candidate)
  -> 成功后替换 AppSnapshot，revision + 1
  -> 发布一次 DataChanged 通知
  -> GUI 线程刷新、清理草稿、显示成功或警告
```

第一版不允许并发写入：保存期间禁用修改入口，重复点击不得提交第二次。读取继续使用上一次已提交快照。通知失败不能改变已提交事实；业务层以 `warnings` 返回，不得诱导再次提交。

### 6.4 错误契约

统一错误结构至少包括 code、message、fieldErrors，以及可选 sourceRow、path 和 technicalCause。技术异常写入日志；用户提示不展示整段堆栈。

| code | 语义 | UI 行为 |
|---|---|---|
| VALIDATION_ERROR | 输入或命令约束不满足，含 `confirmed=false` | 标注字段，保留草稿 |
| NOT_FOUND | 编辑/删除目标已不存在 | 提示并刷新返回列表 |
| REFERENCE_CONFLICT | 默认分类仍被设置、分类范围不兼容或删除引用冲突 | 显示影响摘要和可替代操作 |
| STALE_SNAPSHOT | 基于旧 revision 的编辑/删除/清理/元数据操作 | 刷新最新状态，重新确认后由用户重试 |
| SUBMISSION_CONFLICT | 同一 submissionId 对应的账单内容不同 | 明示已提交且内容不一致，保留当前草稿 |
| UNSUPPORTED_FORMAT | 文件格式未支持 | 返回选择/映射步骤 |
| IMPORT_PREVIEW_STALE | 预览后账本已变化 | 重新校验并展示变化，等待重新确认 |
| STORAGE_READ_FAILED | 读取失败 | 展示重试/恢复入口 |
| STORAGE_WRITE_FAILED | 提交前写入失败 | 保留草稿和已提交快照 |
| UNSUPPORTED_VERSION | 新版或未知结构 | 拒绝可写加载 |
| INSTANCE_LOCKED | 其他实例使用该目录 | 禁止可写启动 |

导入可以出现逐行校验错误并继续预览，不代表整个服务崩溃。只有程序/文件级错误中止当前解析。

## 7. 页面实现规格

### 7.1 路由与页面状态

内部主路由使用 ENTRY、BILLS、IMPORT。分类/标签管理改为 `MetadataManagerDialog` 居中弹层，不新增 `ENTRY_SETTINGS` 导航；旧枚举值仅保留兼容，页面不得再以二级页呈现管理流程。

NavigationService 保存当前草稿和返回上下文，不在每次切换时重新创建整个 AppData。进入编辑通过 billId 加载最新数据；返回使用 ReturnContext 恢复原周期、公共筛选和列表位置。

页面的视觉层级、字段排列、弹层尺寸、筛选控件、日期与时间交互和状态表现以 [UI 与交互设计规格](design/starflow-ui-spec.md) 为准。本文只约束业务结果、路由状态和验收条件。

当前页面结构已按 v1.2 设计整改：记一笔使用内容区中央表单 + sticky 右侧上下文栏；AI 自然语言输入位于记一笔标题区；账单详细使用外层时间范围、双图表、公共筛选和页面级日期导航；导入使用四阶段流程并隐藏已选文件后的拖入区。

| 页面 | 必须实现的组件 | 主要事件 |
|---|---|---|
| ENTRY | 标题区 AI 输入、类型切换、金额、日期/可选时间、用途、分类、多标签、支付方式、备注、保存、最近记录 | Save、Cancel、ManageMetadata、EditRecent、ParseNaturalLanguage |
| MetadataManagerDialog | 记一笔页或失效引用横幅打开的居中弹层；分类/标签独立区、编辑表单、使用频次、启停、删除确认 | Create/Update/Disable/Delete、Close |
| BILLS | 周期控件、摘要、筛选、柱状图、全年日历、选中说明、明细 | ChangePeriod、Filter、SelectBar、SelectDay、Edit、Delete |
| IMPORT | 文件、映射、逐行预览、错误与重复提示、勾选、确认、结果 | Choose、Map、Validate、Confirm、Cancel、ViewBatch |

每页的视觉和交互结构：ENTRY 使用可独立滚动的中央表单 + sticky 右侧上下文栏，AI 自然语言输入位于 ENTRY 标题区；BILLS 使用外层时间范围 + 摘要 + 双图表 + 筛选排序 + 日期分组列表，图表和列表共享外层范围和当前子范围；IMPORT 使用四阶段流程，文件选择成功后隐藏拖入区。详细定义见独立设计规格，避免将设计稿误认为已实现。

每页至少有 EMPTY、READY、BUSY、ERROR 状态。新增页还应区分 NEW/EDIT，导入页使用独立步骤状态机。错误不是整页永久不可用；例如写入失败应允许修正权限后重试。

#### DEV-07 新增、编辑、删除与元数据冻结规则

- 只允许新增账单使用 `draft.json`；编辑账单不生成草稿。编辑离开时若存在未保存修改，仅提示“放弃修改 / 取消”。
- 新增成功后清空金额、用途、备注和标签，保留日期、收支类型作为基线；编辑成功返回账单详细页，并明确提示是否仍符合当前筛选。
- 分类/标签管理二级页的完整表单在往返时保留。返回后若原分类/标签被删除或停用，提示重新确认，其他字段不清空。
- 删除账单、分类、标签前均显示影响摘要；分类/标签删除始终以 `confirmed=true` 执行，引用数大于 0 时展示可展开账单清单。
- 删除被引用分类时按账单类型迁移到对应默认分类，用户可在确认页改选启用且类型兼容的替代项；无引用时不需要替代项。
- 删除标签原子清除全部 `bill.tagIds` 并删除标签，`ImportBatch.acceptedRows` 不回溯。
- 停用分类/标签保留历史引用，只阻止新选择；编辑旧账单可保留原停用项，改选分类或新增标签必须是启用项。
- 全局页面显示失效引用悬浮提醒：统计仅含停用分类/停用标签的引用，展示受影响账单数、停用分类数和停用标签数；可在本次运行期临时关闭，下次启动若问题仍存在则继续显示。点击进入专用清理页。
- 清理页按单笔即时提交；多笔批量改选一次提交。整批最多 500 笔，一次候选、一次提交、一次通知。快照 revision 变化返回 `STALE_SNAPSHOT`，刷新后由用户重新确认。
- 删除分类/标签后清理 `Settings.lastCategoryId` / `lastTagIds` 兼容字段及 `ui-preferences.json` 中的失效引用；删除时改写草稿不是跨文件事务，草稿在下次打开时按最新快照协调并提示。
- 编辑/删除账单仅从账单详细页进入。记一笔页的右侧上下文栏允许只读展示最近账单并提供查看/编辑跳转，但不直接编辑或删除；此条替代旧规则“记一笔页不提供最近记录”。
- 首次初始化账本立即写入 `data.json`；主文件和备份都不存在且没有账本 tmp 时才初始化。主文件损坏、读取失败或仅有 tmp 时显示错误并退出，不覆盖、不删除、不自动恢复，完整恢复界面留给 DEV-15。
- DEV-07 最小启动接线不接入单实例锁，锁与受控退出属于 DEV-15。

### 7.2 记一笔

金额优先展示，默认收支类型可延续上次运行期选择。金额校验：字符串只接受普通十进制，拒绝科学计数法、无穷、NaN、负值、零和超过两位小数；使用 BigDecimal 转分并做 long 精确范围检查。

分类只显示与当前收支兼容的启用项。切换分类保留标签；切换收入/支出导致原分类不兼容时清空分类并提示，不能偷偷换成其他类别。

进入元数据管理时保留完整表单。返回后刷新分类和标签索引，如果原选项被删除或停用，显示提示并要求重新确认；其他字段不清空。新建标签不会自动归入某个分类。

新增成功后清空金额、用途、备注及标签，保留日期和收支类型作为基线。编辑成功保留 id、createdAt、source、importBatchId，并返回来源页；如果记录已经不符合原筛选，明确提示已保存但未出现在当前结果中。

离开新增账单流程或关闭应用时，只要存在未完成输入或已保存草稿，就显示标题“是否保存草稿”和两个按钮“保存”“不保存”。选择“保存”将当前完整输入写入 `draft.json`，成功后继续用户原本的返回/退出；选择“不保存”先删除草稿并清空当前表单，成功后继续；关闭弹窗/取消不触发保存、删除或导航。没有草稿且表单为空时不弹窗。文件操作在后台执行；任一操作失败均阻止原操作并保留输入，显示重试/继续留在页面的提示。

草稿文件与账本 `data.json` 分离，因此成功提交账单与删除草稿存在跨文件崩溃间隙：DEV-06 在进程仍运行时锁住重复提交并允许重试删除；DEV-07 接入真实新增服务时必须验证应用在“账单已提交、草稿尚未删除”期间异常退出后不会重复创建账单。不得把“启动时再删除”当作充分的幂等保证；具体幂等提交契约在 DEV-07 实现前冻结。

### 7.3 分类与标签管理

名称修改只改变元数据对象，历史账单通过 ID 自动显示新名称。类别范围从 BOTH 改成 EXPENSE 等操作，若导致已有关联账单不兼容则拒绝；首版不实现复杂的自动迁移。

停用保留历史引用，新账单不能添加停用项。编辑旧账单可以保留其原有停用项，但不能新增其他停用项；若改变收支导致旧分类不兼容，仍需重选。

删除分类：内置与普通分类规则一致。未引用时确认后删除；有引用时指定启用且与每笔账单类型兼容的替代分类，迁移引用和删除作为一次事务，不连带删除账单。BOTH 类别可分别指定收入/支出替代项，或选择一个 BOTH 项；不允许引用被删除项自身，没有合法替代项则要求先创建。删除标签时显示引用笔数，确认后清除所有 bill.tagIds 中的关联再删除 Tag。删除同时清理查询、持久化偏好与草稿中的失效引用。

### 7.4 账单详细

摘要区显示“当前周期 + 公共筛选”的收入、支出、结余，不随点击某一日缩成单日总额；列表上方另显示“选中范围合计”，避免口径混淆。

列表排序：occurredAt 降序 → createdAt 降序 → id 稳定排序。字段为时间、类型、金额、分类、标签、用途、支付方式、操作；长备注展开显示。分页或虚拟列表只影响显示，不影响总额计算。

公共筛选包含类型、分类、多标签、关键词，可增加临时 importBatchId。关键词匹配用途、备注、分类名和标签名；按同一规则去首尾空白并比较。分类、标签不匹配组合可以返回空结果，不擅自替用户清空条件。

删除账单先展示摘要确认，成功后所有图表重新计算。没有记录时区分“当前周期无账单”和“筛选后无结果”，分别提供记账入口与清除筛选入口。

UI 层采用最外层自定义时间范围约束图表和列表：左为总览柱状图、右为全年每日热力点阵；图表 1 右上角切换年/月/周、底部居中切换子范围，图表 2 右上角切换收入/支出/总额并与公共筛选类型共享状态。下方为公共筛选、排序和按日分组列表。日期组标题只显示日期和笔数；页面右侧提供日期导航轨，管理整页滚动，点击只定位不改变筛选。金额排序时自动改用普通列表。编辑账单在详细页内使用居中弹层，不使用草稿。双日历、日期导航轨、筛选胶囊和回退规则见 [UI 与交互设计规格](design/starflow-ui-spec.md)。

### 7.5 AI 区域

左侧栏底部保留“AI 建议 / 后续功能”占位；AI 自然语言输入位于记一笔页标题区，不再使用横跨全应用的固定输入带。V1.0 未接入模型时，两者都必须明确显示尚未开放，不伪造建议或解析结果。不要增加 AI 历史实体、API Key 设置页或网络依赖。确定具体功能后再讨论输入数据、生成时机、本地/远程方式和是否保存结果。具体视觉和确认流程见 [UI 与交互设计规格](design/starflow-ui-spec.md)。

## 8. 统计与联动算法

### 8.1 所有区域共享一套数据来源

先用 BillQuery 得到公共匹配集合 base，再按各区域日期范围聚合。

```text
base       = 当前快照中满足公共筛选的账单
period     = mode + anchorDate 对应范围
barTotals  = base 在 period 内按桶分别汇总收入/支出
calendar   = base 在 anchorDate 所在自然年内按日汇总
summary    = base 在 period 内的收入/支出/结余
list       = base 与当前 selection 范围、临时类型的交集
```

selection=NONE 时 list 范围为 period，不是全部历史。选择柱或日不会缩小 barTotals 的计算基数，否则被选柱的分母会变化、占比失去意义。

### 8.2 周期分桶

内部 DateRange 为日期的左闭右开范围，匹配 `occurredAt.toLocalDate()`。若使用时间比较，则统一转换为对应日期零点边界。

```text
YEAR:
  start = 当年 1 月 1 日
  end   = 下一年 1 月 1 日
  buckets = 12 个自然月

MONTH:
  start = 当月 1 日
  end   = 下月 1 日
  cursor = start
  while cursor < end:
      nextMonday = cursor 之后最近的周一（不含 cursor）
      bucketEnd = min(nextMonday, end)
      添加 [cursor, bucketEnd)
      cursor = bucketEnd

WEEK:
  start = anchorDate 所在周的周一
  end   = start + 7 天
  buckets = 7 个 [day, day + 1 天)
```

月模式显示真实日期标签，例如“11/1”“11/2–11/8”，不把相邻月份算入本月。跨年周保留完整 7 日柱；日历只显示锚点所在年，对该周在本年的交集高亮，并提示跨年。

### 8.3 SelectionState

状态可用 JDK 21 的普通类或 record 加 enum 表达，统一由应用层维护：

```text
NONE
PERIOD(range, temporaryType?)
DAY(date)
```

只能有一种生效选择。不能同时保存“选中 3 月支出”和“选中 11 月某日”，再靠多个布尔值判断优先级。

| 用户事件 | 状态变化 | 界面结果 |
|---|---|---|
| 切换模式 | 保留 anchorDate，selection=NONE | 重分桶，列表回新周期 |
| 前后周期 | 按模式移动锚点，清选择 | 公共筛选保留 |
| 点击类型柱 | PERIOD(桶范围, INCOME/EXPENSE) | 日历范围高亮，列表限区间及类型 |
| 再点同一柱 | NONE | 恢复当前周期明细 |
| 点击日历日 | anchorDate=该日，DAY(该日) | 对应桶占比高亮，列表为当天 |
| 修改公共筛选 | query 更新，selection=NONE | 三个区域同口径重算 |
| 清除图表选择 | NONE | 不清公共筛选，不跳全历史 |
| 清除筛选 | 空 query，NONE | 保留当前周期 |
| 切换日历指标 | DAY 保留；PERIOD 清除临时类型但保留范围 | 避免隐藏的收入/支出限制冲突 |

点击柱时建议同步日历指标为该柱类型。点击日历日清除旧柱产生的临时类型，但保留公共类型筛选。如果月/周模式下点击了当前周期外的日历格，应先移动锚点，再定位桶。

跨年周点击邻年某一天的柱时，将锚点更新为该日；完整周范围不变，日历切换到该日年份。

### 8.4 日占比高亮

按相同公共筛选、相同类型计算：

```text
incomeRatio  = dayIncomeCent  / bucketIncomeCent
expenseRatio = dayExpenseCent / bucketExpenseCent
highlightHeight = barHeight * ratio
```

分母为 0 则比值为 0；周模式的每桶就是一天，非零柱占比为 100%。收入支出分别计算，不使用净结余当分母，不按记录数量计算。

例如在年视图中，月支出 2000 元、点击日支出 100 元，该月支出柱高亮 5%；月收入 5000 元、当日收入 1000 元，该月收入柱高亮 20%。月视图的分母是所属周桶金额，而非整月金额。开启分类筛选后，分子分母都必须同步过滤。

金额在聚合前后保持 long，只有绘制比例时转 double。若计算结果因错误越界，应记录异常并检查聚合口径，不靠永久 clamp 掩盖错误；绘图层可对微小浮点误差限制到 [0,1]。

### 8.5 全年日历

生成锚点年 1 月 1 日至下一年 1 月 1 日的所有日期，自动覆盖 365/366 天。按周排列，补位格没有日期、不可点击；过去零值日可点，未来日弱化不可点。

指标：INCOME=日收入，EXPENSE=日支出，TOTAL=日收入+日支出，TOTAL 不是结余。

首版强度采用零值加四档，以全年筛选后的最大日值 M 为基准：0、(0,25%]、(25%,50%]、(50%,75%]、(75%,100%]。M=0 时全为零值。点击选择不重新计算 M，因此不会出现点击后颜色整体变深的跳变。

三种视觉信息分开：格子深浅=金额强度；区间背景/边框=当前周期或柱范围；选中描边=单日选择。Tooltip 显示日期、收入、支出及当前指标金额。

### 8.6 重算与性能

首版可以在每次快照或查询变化时线性扫描账单，不要提前缓存多份过期统计。将一次计算生成的 StatisticsView 同时交给柱图、日历和列表，避免它们读取不同 revision。

若后台计算较慢，为请求分配递增 requestId，返回时只显示最新请求且 revision 匹配的结果；旧计算不能覆盖新筛选界面。数据量上升后先测量，再考虑日期索引和缓存。

## 9. 账单导入实现

### 9.1 导入状态机

```text
IDLE -> FILE_SELECTED -> PARSING -> MAPPING -> PREVIEW
PREVIEW -> MAPPING                 修改映射后重新校验
PREVIEW -> COMMITTING -> RESULT    保存成功
COMMITTING -> PREVIEW              保存失败，保留选择
FILE_SELECTED/PARSING/MAPPING/PREVIEW -> IDLE  明确取消
COMMITTING -> 等待提交结果                   不允许取消磁盘提交
```

PARSE/COMMIT 期间禁用重复启动。取消后台解析使用任务取消标记；旧任务完成后不得把已取消的预览重新显示出来。

### 9.2 导入流水线

1. 检查扩展名、实际格式和可读性。第一版只开放已经实现的 CSV 适配器。
2. 识别编码、BOM、表头位置和平台格式。识别失败要求用户映射，不凭文件名直接判断平台。
3. 解析为 RawRow，保留物理行号/记录位置、原始值和解析诊断。CSV 引号内换行不能按多笔业务行处理。
4. 使用 FieldMapping 转为标准字段，金额转分、日期严格解析、收支类型按平台枚举映射。
5. 检查必要字段、金额、日期、分类兼容和标签引用，生成逐行 errors。
6. 对合法行检查已有账单和本文件内的疑似重复。
7. 生成 ImportSession，不产生正式 Bill，不修改 AppData。
8. 用户决定哪些合法行导入，确认后基于最新快照重新检查，再统一提交。

适配接口建议为 `supports(fileInfo)`、`parse(input)`、`normalize(rawRow, mapping)`。通用 CSV 语法解析与微信/支付宝的列语义分开，避免每个平台都重复写 CSV parser。

### 9.3 日期、类型和分类

不能简单对金额取绝对值，再用文字中是否包含“收”判断类型。金额正负、退款、关闭状态、平台交易状态必须按明确格式解释。不支持的特殊行标为需处理，不静默计入普通收入。

未匹配分类时要求用户逐行或批量指定兼容分类。若使用“其他收入/其他支出”作为导入兜底，必须在 UI 明示并使用真实存在的 Category ID。标签可批量增加，但不由分类自动派生。

### 9.4 重复候选

第一版内容规则采用“类型 + 发生日期/可用时间 + 金额分值 + 规范化用途”，对同一批输入使用统一时间精度。查询索引返回候选而不是直接丢弃记录；同额同用途可能是真实两笔。

文件内比较需要包括之前已见合法行，不能只跟数据库比较。疑似重复默认不选中，用户可以明确保留。外部交易号更可靠，但当前核心模型未持久化该字段，后续引入时需补实体和版本迁移；不能声称首版已经实现基于交易号的跨会话去重。

内容键建议通过无歧义的结构化字段序列编码后计算 SHA-256，而不是简单拼接带分隔符的文本。编辑账单后重新计算键。date-only 导入与精确时间账单的候选比较要按日期兜底，避免“00:00 与 12:10 不同”导致明显重复完全漏报。

### 9.5 提交与计数

ImportSession 记录 baseRevision。确认时如果账本 revision 已变化，重新校验预览；如果候选状态变化，返回 IMPORT_PREVIEW_STALE 并要求用户重新确认，不能静默改变勾选结果后导入。

将选中行转换成 Bill，生成一个 ImportBatch，所有账单共享该 batchId。账单、批次以及需要的关联修改一起进入候选快照，只保存一次。acceptedRows=0 时不提交，显示“没有可导入记录”。

示例：100 行中 80 导入、5 无效、15 跳过，其中 10 是疑似重复，则 totalRows=100、acceptedRows=80、invalidRows=5、skippedRows=15、duplicateRows=10。重复数不再加入总数。

成功页提供“查看本次导入”，携带 importBatchId 进入账单详细。进入时清理旧公共筛选，定位到批次最新一笔发生日并显示其所在年度；明确提示该周期是否只覆盖批次部分记录，用户可切换年份。不要为了查看跨年批次悄悄改坏正常的当前周期查询规则。

## 10. 本地存储与异常恢复

### 10.1 data.json 的角色

data.json 是完整业务快照，包含六类实体。一个文件便于一次提交跨实体修改，例如删除标签并清理所有账单引用。数组内使用 ID 建关联，不需要拆成多个业务文件。

普通 toString 不能作为持久化接口：它不保证 JSON 语法、转义、嵌套和时间格式。使用独立 JsonCodec 及经批准的库；日志输出和存储输出分离。

只在退出写文件会丢失异常退出前整段会话。正式实现采用业务修改即时保存，退出检查剩余写入与草稿。

### 10.2 文件布局

```text
<data-dir>/
├─ data.json                  # 当前有效业务快照
├─ data.json.bak              # 上一次有效快照
├─ data.json.tmp              # 正在写入的候选
├─ data.json.bak.tmp          # 更新备份时的临时文件
├─ draft.json                 # 用户明确保存的记一笔草稿
├─ draft-*.tmp                # 单次草稿写入的同目录临时文件，成功后原子替换为 draft.json
├─ app.lock                   # 使用真实文件锁判断占用
└─ recovery/                  # 恢复前保留损坏原件
```

锁文件存在不代表程序正在运行，以文件锁获取结果为准。默认单实例可写；第二个实例不得绕过锁。不得把 tmp 的修改时间较新当作它一定已经提交的证据。

### 10.3 启动算法

1. 解析并规范化数据目录，创建目录失败则终止可写启动。
2. 获取该目录独占锁。
3. 主文件和备份都不存在，且没有异常残留时，执行首次初始化；独立草稿文件不参与账本初始化与快照校验。
4. 主文件存在则严格反序列化，检查版本、字段、UUID 唯一性和所有引用。
5. 构建 Category、Tag、ImportBatch 的 UUID Map，逐笔检查外键和分类范围。
6. 业务校验通过后生成 AppSnapshot，清空临时选择，进入记一笔；页面单独读取 `draft.json`，有草稿则恢复，无草稿则保持空白。
7. 主文件无效或缺失但存在备份/异常 tmp 时，进入恢复分支，不能直接初始化空账本。

首次初始化创建默认元数据和 Settings，不生成模拟账单。建议内置支出分类为餐饮、交通、购物、学习、娱乐、其他支出；收入为工资、生活费、其他收入。具体名称可组内调整，默认配置只在首次初始化读取，正常重启不覆盖用户修改。

启动只把正式 `draft.json` 作为可恢复草稿；`draft-*.tmp` 永远不是已保存版本，崩溃遗留的临时文件不会被当作草稿恢复。加锁后的残留临时文件清理由 DEV-15 统一处理。

### 10.4 保存算法与提交点

```text
A. 在唯一写入门禁内，基于当前快照构建候选。
B. 验证候选，设置 savedAt，编码为 UTF-8 JSON。
C. 写 data.json.tmp，flush/close，必要时 force 文件缓冲。
D. 回读 tmp，验证可解析且业务结构正确。
E. 若当前主文件有效，复制为 bak.tmp，验证后安全替换 bak。
F. 原子替换 tmp -> data.json。此处是磁盘提交点。
G. 安装新的内存快照，revision + 1。
H. 发出 DataChanged，返回成功。
```

F 之前失败：旧主文件和内存保持不变，保留表单或导入预览。不得先更新内存后再尝试写文件。

F 成功后的通知/界面刷新失败不能重新报告“账单没保存”并诱导再次创建：磁盘已经提交，应从已提交状态恢复界面。若替换调用抛出异常且无法确定磁盘结果，重新读取并验证主文件，与候选/旧快照比较，确认提交状态后再反馈；不得盲目重试新增。

备份更新失败时停止本次主文件替换。不能用损坏主文件覆盖好的备份。恢复损坏账本时先归档原件，再执行明确的恢复路径，不套用“将当前主文件备份”逻辑。

同目录临时文件有利于原子移动；若文件系统不支持原子替换，首版返回明确失败并保留原文件。若后续实现降级替换，必须单独测试并说明保证范围。刷盘和原子替换降低损坏风险，不宣称所有硬件断电场景绝对无损。

### 10.5 恢复矩阵

| 检查结果 | 处理 |
|---|---|
| 主文件有效 | 使用主文件，旧 tmp 不自动提交 |
| 主文件损坏，备份有效 | 展示诊断，经用户确认后归档原件并恢复备份 |
| 主文件缺失，备份有效 | 按异常恢复处理，不创建空账本 |
| 只有 tmp 或多个残留文件 | 保留现场并提示恢复诊断，不自动选“最新” |
| 主文件和备份都损坏 | 保留文件，提供重试/退出；新建账本必须明确选择 |
| 主文件版本高于程序支持 | 拒绝可写加载，不回退旧备份覆盖新版 |
| 业务关联缺失/重复 ID | 判定账本无效，不静默丢记录 |
| 仅偏好引用失效 | 清理对应筛选并提示，交易数据保留 |
| 锁冲突/权限错误 | 给出明确路径和原因，不返回空成功结果 |

每次账本恢复都明确说明备份时间和可能缺失最近修改。草稿“不保存”会删除用户明确保存的内容，因此必须在退出/离开确认中显式选择；普通记账不重复弹出无关确认。

### 10.6 读写时机与版本

| 操作 | 持久化行为 |
|---|---|
| 新增、编辑、删除账单 | 即时完整快照提交 |
| 分类/标签变更 | 连同引用修改一起提交 |
| 导入预览/取消 | 不写业务文件 |
| 导入确认 | 账单+批次一次提交 |
| 记账草稿输入 | 不自动写文件；只更新当前页面内存 |
| 明确保存草稿 | 原子替换数据目录下唯一的 `draft.json`；不改账本快照或 revision |
| 明确不保存草稿 | 删除 `draft.json` 成功后才清空表单并继续离开 |
| 图表点击 | 不保存临时选择 |
| 偏好变化 | 合并保存或离开统计页/退出时保存，必须基于最新快照 |
| 退出 | 有草稿/新增表单输入时询问保存或不保存；取消保留状态；等待写入，保存未提交偏好，释放锁 |

schemaVersion 初始为 1。破坏兼容的变更必须增加版本并提供迁移函数，迁移前备份、迁移后完整校验。不要依靠库的“忽略未知字段”读取新版再写回，这会丢失新字段。

旧文档对原型 localStorage、amount 单位、枚举和字段的描述未在本仓库核实，收到原型后才能判断。当前不自动迁移网页演示数据，也不声称已有迁移工具；未来如需迁移，必须确认原金额单位并显式映射，不能猜测转换倍率。

## 11. 完整运行流程与失败分支

| 流程 | 入口与主要步骤 | 失败/取消处理 |
|---|---|---|
| 启动 | 路径→锁→加载→版本/引用校验→快照→首屏 | 恢复/重试/退出，不静默初始化 |
| 新增 | 表单→校验→命令→候选→保存→刷新 | 保留草稿并标注错误 |
| 编辑 | billId→最新对象→草稿→校验→保存→返回上下文 | 对象不存在则提示；取消不修改 |
| 删除 | 摘要确认→候选移除→保存→重算 | 取消无变化，失败不移除 UI 行 |
| 管理往返 | 保留完整表单草稿→管理→刷新元数据→返回 | 失效选择提示，保留其他输入 |
| 分类修改 | 检查名称/范围/引用→构建迁移候选→提交 | 无合法替代项或范围不兼容时拒绝；迁移失败不删分类、不改账单 |
| 标签删除 | 引用数确认→清除账单关联→删实体→提交 | 原子失败则全部不变 |
| 周期切换 | 更新锚点/模式→清选择→一次计算 | 空周期正常显示零值 |
| 点击柱 | 获取桶/类型→PERIOD→日历高亮与明细 | 不改变全图金额基数 |
| 点击日 | 移锚点→DAY→找桶→占比→明细 | 补位格/未来格不触发 |
| 筛选 | 更新 query→清选择→同一快照重算 | 旧异步结果丢弃 |
| 导入预览 | 文件→适配→规范化→校验/去重→预览 | 行错误可展示，文件错误可重选 |
| 导入提交 | 检查 revision→复核→批次+账单→一次提交 | 过期预览重确认；失败保留预览 |
| 导入取消 | 解析/映射/预览阶段确认放弃→取消任务→清理 session | COMMITTING 等待结果；已提交批次不能靠取消撤销 |
| 离开新增账单流程 | 若存在当前输入或已保存草稿，弹出“是否保存草稿”，按钮“保存”“不保存”；保存写入唯一 `draft.json`，不保存删除草稿；关闭弹窗取消返回 | 无待处理草稿直接离开；文件操作失败留在原页并保留输入 |
| 退出 | 若有草稿先询问保存/不保存，取消保留草稿；等待当前写入→偏好落盘→释放锁 | 写入失败取消退出；账单成功但草稿清理失败时禁止重复提交，重试清理；禁止写入中强关 |
| AI 点击 | 占位提示 | 不发网络请求 |

## 12. 三人分工与交付契约

当前尚未确定具体负责人。下面是推荐分工，由组内在[协作约定](collaboration.md)按 GitHub 账号认领；不把姓名绑定到角色。

| 负责人 | 主模块 | 第一阶段交付 | 后续交付 |
|---|---|---|---|
| A：数据与业务 | domain.model/validation、persistence、BillService、MetadataService、CommitCoordinator | 实体、统一校验、内存仓储、JSON 往返、安全保存 | 启动恢复、关联修改、锁、打包数据路径 |
| B：主界面与交互 | ui（不含 C 负责的统计组件）、NavigationService、Presenter、草稿状态 | 三项导航、记账表单、管理二级页、假数据列表 | 账单列表、页面集成、导入预览界面、空态和错误态 |
| C：统计与导入 | QueryService、StatisticsService、DateRange、分桶、ui/component/statistics、importer、ImportService | 筛选接口、纯算法、统计 DTO 和图表组件 | 柱图/日历绘制及命中、平台适配、重复候选、批次计数、边界测试 |

共同维护 AppData、BillQuery、StatisticsView 和命令接口。A 不负责给图表算另一套数据，B 不在点击回调里实现分桶，C 不直接写 data.json。

### 12.1 并行开发顺序

1. 三人先用一次接口评审确定实体和 DTO 字段；完成之前不要各自新建同名不同结构的 Bill。
2. A 提供 InMemoryRepository 及固定假数据，B 先做完整输入和错误显示，C 先用纯 Java 列表验证统计。
3. C 提供读取 StatisticsView 的柱图/日历组件，B 集成到页面并维护导航与筛选事件；不得改用临时模拟数组格式。原型收到后再提取视觉规则，不把 DOM 结构当 Java 架构。
4. A 的安全保存接入后，B 的保存成功逻辑才清空表单；导入服务也复用同一 CommitCoordinator。
5. C 的导入核心和 B 的预览表格联调时，双方按 ImportRowDraft 对齐；不能各自解释“无效/重复/跳过”。
6. 临近交付，C 协助图表边界和导入测试，A 负责恢复/环境与打包，B 统一交互和演示流程。

### 12.2 评审责任

- A 的存储改动由 C 检查失败路径，B 检查错误是否能在页面表达。
- B 的联动改动由 C 用固定账单验证金额，A 检查是否绕过服务直接修改实体。
- C 的导入改动由 A 检查事务和关联，B 检查预览结果是否足够解释给用户。
- 每个人都要能解释启动、保存、联动和导入主流程，避免只有一个成员能演示完整程序。

## 13. 开发任务清单与依赖

任务按可交付结果划分，不以“写完一个类”作为完成标准。DEV-01 至 DEV-07 已完成。DEV-08、DEV-09、DEV-10 可并行推进；DEV-11 开始前必须完成独立阶段 EXT-UI-01（DEV-07 后界面整改）。EXT-UI-01 不替代任何 DEV 编号，也不改变 DEV-08 至 DEV-16 的原有顺序和依赖。其余状态见 13.5 的验证记录；外部网页同名功能不能直接勾选。

| ID | 负责人 | 任务 | 依赖 | 完成条件 |
|---|---|---|---|---|
| DEV-01 | 全员 | 确认 GUI/JDK/构建/库与规则基线 | 无 | 三人统一环境与字段，不存在待选冲突版本 |
| DEV-02 | A | 工程骨架、AppPaths、默认配置、Clock 注入 | 01 | 新机器可运行核心测试，路径不依赖 cwd |
| DEV-03 | A | 六实体、枚举、校验与 ID 索引 | 02 | 非法字段/悬空引用被准确拒绝 |
| DEV-04 | A | JsonCodec 与保存/恢复仓储 | 03 | 往返正确，写入失败保持旧状态 |
| DEV-05 | A | 快照、门禁、提交协调器和变更通知 | 04 | 连点不会重复；偏好不覆盖账单 |
| DEV-06 | B | 导航、记账草稿和可替换服务连接 | 01、03 | 主页面和二级页能往返保留草稿 |
| DEV-07 | A+B（A 主业务/存储，B 主页面） | 新增/编辑/删除及元数据闭环 | 05、06 | 已完成；账单提交与 `draft.json` 清理间异常退出不会重复新增 |
| DEV-08 | C | BillQuery、排序与列表 DTO | 03 | 类型/分类/标签/关键词口径统一 |
| DEV-09 | C | 周期分桶、每日聚合与比例 | 08 | 闰年、月边界、跨年周和除零用例通过 |
| DEV-10 | C（B 集成） | 柱图与全年日历组件 | 06、09 | 命中返回明确桶/日期，可绘制局部占比 |
| DEV-11 | B+C | 联动状态机与列表整合 | 08、09、10 | 所有事件按同一快照更新，无全历史误筛 |
| DEV-12 | C | 一种确定 CSV 格式的预览适配 | 03、08 | 引号/编码/日期错误可定位，取消不写入 |
| DEV-13 | C+A | 去重、批次、原子提交 | 05、12 | 过期预览处理正确，失败无部分导入 |
| DEV-14 | B+C | 导入步骤页面与结果 | 06、12、13 | 预览可解释，合法重复可保留 |
| DEV-15 | A+B | 真实账本启动恢复、退出、单实例锁和异常界面 | 04、05、07 | 账本与草稿独立恢复；锁先于任何可写数据访问；草稿/账单写入受控退出；不静默丢数据 |
| DEV-16 | 全员 | 完整联调、README、打包和新环境演示 | 07、11、14、15 | 核心验收通过，支持范围准确 |
| EXT-UI-01 | B 主交互，A/C 评审 | DEV-07 后界面整改：全局壳层、记一笔、账单详细与导入页对齐 UI 规格 v1.2 | 07；可与 08、09、10 并行，必须在 11 前完成 | 1280×800 与 1440×900 无横向溢出；AI/右栏/分类/图表/双日历/日期导航/导入交互符合规格；人工 GUI 验收通过 |
| EXT-01 | C+B | 其他平台/Excel | 14、依赖许可 | 样本解析正确，格式能力有记录 |
| EXT-02 | 全员 | AI 建议 | 独立需求确认 | 未确认前不开发网络能力 |

### 13.1 实施节奏

先完成 DEV-01～05 的存储底座，同时 B 做页面骨架、C 做纯算法。随后优先接通一次真实新增并重启，再做编辑和元数据；不要等全部页面画好后才发现保存机制无法工作。

接下来完成 DEV-08～11，使用可手算的小数据验证每根柱和每个日格。最后接导入，避免在账单模型和保存事务尚未稳定时批量产生错误数据。

每个阶段结束演示一个闭环，记录未完成项；没有必要编造固定天数。实际日程按课程安排和三人空闲时间拆分，但依赖顺序不变。

UI 设计规格已于 2026-12-01 更新至 v1.2。实现仍保留 DEV-01 至 DEV-16 原编号和顺序，额外设立 EXT-UI-01 作为 DEV-07 后的独立界面整改阶段；EXT-UI-01 不替代新增/编辑/删除、查询、分桶、图表或联动任务。

- DEV-07 已完成。
- DEV-08、DEV-09、DEV-10 按原依赖并行推进，不被 EXT-UI-01 阻塞。
- EXT-UI-01 应在 DEV-11 开始前完成。DEV-10 组件开发期间可按 v1.2 规格调整布局和状态接口。
- DEV-11 负责最终数据接线和联动验收，不承担 EXT-UI-01 已定义的视觉与交互返工。
- DEV-12 至 DEV-16 的原编号和依赖保持不变。

EXT-UI-01 范围：

1. 全局壳层：Windows 风格顶部栏、可折叠左侧三项导航、左侧 AI 占位和统一视觉 token。
2. 记一笔：标题区 AI 输入、可独立滚动的中央表单、sticky 右侧概览/趋势/最近账单、原位展开、标签式分类与标签复用组件、日期日历、时间轮盘、草稿状态胶囊。
3. 账单详细：外层时间范围、摘要、双图表、自动粒度、一体化双日历、筛选、排序、日期分组列表、页面级日期导航轨、居中编辑弹层和返回上下文。
4. 导入：四阶段流程、已选文件信息、自动识别确认、行预览修改、重复/无效处理、AI 增强会话开关、冲突批量决策和结果页。
5. 最终截图整改：AI 解析仅保留填入/取消、右栏展开居中贴底、热力图收支语义与持平颜色、柱状图类型联动。
6. 完成空/错/加载状态、键盘与焦点、回退方案实测和人工 GUI 验收。

实施前先核对 [UI 与交互设计规格](design/starflow-ui-spec.md) 的已确认项与回退表。原型目录为 [frontend-prototype](design/frontend-prototype/README.md)，原型只作为视觉和交互参考，不改变 Java 数据访问和提交规则。

### 13.2 Definition of Done

一个开发任务只有同时满足以下条件才可关闭：正常流程可用、错误有明确反馈、影响的持久化重启后正确、相关边界检查通过、接口和文档与实现一致、另一位成员完成检查。

纯 UI 样式调整不必新写测试；金额、日期、事务、引用和导入等核心规则应有针对性自动测试。不要为 getter 或复制实现逻辑的断言制造“测试很多”的假象。

### 13.3 UI 与交互设计规格

2026-12-01 完成 [UI 与交互设计规格](design/starflow-ui-spec.md) v1.2 整改。该文档覆盖高级白/冷灰/品牌蓝视觉 token、Windows 风格顶部栏、可折叠左侧导航、记一笔标题区 AI 自然语言输入、记一笔内容区双栏与 sticky 右侧上下文栏、标签式分类选择器与标签输入器、日期与时间控件、账单详细外层时间范围/自动粒度/双图表/双日历/筛选排序/分组列表/页面级日期导航轨、居中编辑弹层、四阶段导入、AI 增强导入、空错状态、键盘焦点和回退方案。

本规格只代表设计和交互定稿，不代表页面或 AI 能力已经实现。页面实施时同时遵守本文业务规则和规格文档；实现与设计发生偏差时，必须在 PR 中说明原因并更新对应章节，不得静默改变。原型目录为 [frontend-prototype](design/frontend-prototype/README.md)。

### 13.4 设计与规则变更记录

本轮只完成 UI 与交互设计文档，不代表下列页面已经实现。旧结论保留在表中，便于后续评审和实现时核对。

| 旧规则或状态 | 新设计 | 状态 |
|---|---|---|
| 记一笔页不提供最近记录 | 右侧上下文栏只读展示最近账单，并提供查看和编辑跳转；编辑/删除仍从账单详细页承载 | 设计已定，待实现 |
| 左侧栏底部仅 AI 占位 | 左侧全局栏保留 AI 占位；记一笔另有右侧上下文栏，不计入主导航 | 设计已定，待实现 |
| 第一版不接 AI | 记一笔标题区 AI 与左侧 AI 建议保留明确“未开放”状态；AI 增强导入为可选能力，未接入时自动回退普通导入 | 设计已定，实施另评 |
| 账单详细为柱状图和全年日历 | 左侧总览柱状图、右侧全年每日消费热力点阵；下方筛选排序和日期分组列表 | 设计已定，待实现 |
| 列表排序固定为时间降序 | 新增排序选项；金额排序时自动切换普通列表，时间分组规则仍为默认 | 设计已定，待实现 |
| 编辑账单流程只写从详细页进入 | 保持从详细页进入，改为页内居中弹层，无草稿，保存后保持列表滚动位置 | 设计已定，待实现 |
| 侧栏固定展开 | 左侧允许折叠为仅图标；右侧上下文栏只在记一笔出现且不随左侧折叠 | 设计已定，待实现 |
| 旧记一笔 AI 输入位置 | AI 自然语言输入位于记一笔标题区；折叠后 AI 建议悬停动画展开，全应用无固定 AI 输入带 | 设计已定，待实现 |
| 分类卡网格 | 改为标签式输入框 + 下拉候选 + 搜索 + 创建 | 设计已定，待实现 |
| DEV 实施顺序 | 保留 DEV-01 至 DEV-16 原编号；新增独立 EXT-UI-01，于 DEV-07 后、DEV-11 前完成 | 立项 |
| AI 解析“继续补充”按钮 | 删除；仅保留“填入表单”和“取消”；删除快捷示例旁额外 AI 入口 | 设计已定，待实现 |
| 热力图“少/多”图例 | 收/支模式使用收入/支出语义；总模式使用净支出红、持平蓝、净收入绿 | 设计已定，待实现 |
| 柱状图点击仅高亮 | 点击柱体同时切换图表 2 与公共筛选的收/支/总唯一状态 | 设计已定，待实现 |
| 右侧栏贴窗口拉满 | 改为内容区双栏，右栏 sticky，中央表单独立滚动 | 设计已定，待实现 |
| 图表与自定义范围各自独立 | 自定义范围作为最外层，图表在范围内自动粒度展示；图表 2 收支与公共筛选共享状态 | 设计已定，待实现 |
| 双日历反向提示 | 反向选择直接清空双端点并提示重选；固定 6 行高度 | 设计已定，待实现 |
| 导入显示映射编辑器 | 映射由业务层识别，用户确认失败项；文件选择后隐藏拖入区 | 设计已定，待实现 |
| 最近账单点击后继续留在右栏 | 点击后原位浮层展开；查看详情/编辑会带上下文跳转，返回时恢复展开与滚动位置 | 设计已定，待实现 |
| 导入分类一律使用默认分类 | 文件分类、AI 分类按冲突决策表处理；无可用分类时仍可回退默认分类并提示 | 设计已定，实施另评 |
| 日期范围修改立即改变筛选 | 双日历使用草稿范围；点击清空/修改后仍需“应用日期范围”才改变图表和列表 | 设计已定，待实现 |
| 设置项当前未定义 | 最近账单 3–5 条与 AI 导入偏好为后续设置专题；AI 增强开关按每次导入会话选择 | 后续专题 |


### 13.5 本次基础初始化进度

| 任务 | 状态 | 已完成与验证 | 剩余事项 |
|---|---|---|---|
| DEV-01 | 部分完成 | JDK 21、Maven/Wrapper、依赖与业务规则均已确认并配置 | 共享 Java 模型/DTO/Result/端口仍需团队评审 |
| DEV-02 | 已完成 | App、Swing 骨架、AppPaths、Maven/Wrapper、JUnit、可注入 Clock 和默认配置已完成；DEV-07 将默认配置更新为 9 个收支分类加 1 个 BOTH 默认分类 | 锁、生命周期和持久化启动/退出仍属于后续任务 |
| DEV-03 | 已完成 | 六实体、枚举、领域异常、名称与 UUID 唯一性、引用完整性、分类范围、批次来源和 ID 索引已实现；相关 JUnit 覆盖正常与失败路径 | 后续服务层需基于该冻结契约接入 CRUD |
| DEV-04 | 已完成 | `JsonCodec` 严格 JSON 编解码、固定时间格式、未知/缺失字段拒绝、DTO 到领域构造与 `AppSnapshot` 引用校验已完成；`JsonFileRepository` 实现临时文件回读校验、备份更新、原子替换和显式备份恢复，故障注入覆盖提交前失败与主文件保护 | 锁、启动恢复编排和用户确认界面属于 DEV-15；本次未接 UI |
| DEV-05 | 已完成 | `Result<T>`、`SnapshotStore`、非阻塞修改门禁、提交协调器、同步 `DataChanged` 通知和 `commitSettings` 已实现；成功提交先写盘后安装快照，revision 恰好 +1，失败保留旧快照，监听器异常不改变已成功提交 | 偏好批量/退出保存、真实启动加载与恢复编排分别属于后续服务或 DEV-15；本阶段未接 UI |
| DEV-06 | 已完成 | 三项主导航和新增账单表单骨架；独立 `EntryDraft` 值对象、应用层 `EntryDraftService`/存储端口；明确保存才写唯一 `draft.json`，启动异步恢复；退出/离开提示为“是否保存草稿”且仅“保存”“不保存”，关闭弹窗取消；文件操作后台执行；提交期间禁用所有表单控件；提交成功后清理，失败时保留表单；账单已成功但清理失败时锁住重复提交并提供重试 | DEV-06 核心实现已完成；真实账单提交/跨文件崩溃幂等已由 DEV-07 验证；分类/多标签二级页和最近记录的后续 UI 细节纳入 EXT-UI-01 |
| DEV-07-A：账单与元数据业务/存储 | 已完成 | 已实现账单新增/编辑/删除、批量引用修改、分类/标签增改启停删、默认分类、引用摘要与停用提醒；加入 `submissionId` 幂等、`baseRevision` 冲突、实体/JSON 迁移、首次初始化与重启加载；新增业务、失败保留、重启幂等、并发创建串行化和启动保护测试 | 已结束；后续问题纳入 EXT-UI-01 整改范围 |
本机 JDK 21.0.12.1 / Maven 3.9.16 已于 2026-11-19 运行 `clean verify`：99 个用例全部通过；新增 DEV-05 覆盖先保存后替换、revision 恰好 +1、失败保持旧快照、异常后重新读取确认、非连续 revision 拒绝、非阻塞 BUSY、门禁内偏好重放、读取旧快照、同步通知隔离和监听器异常不误报保存失败，并增加协调器与真实 JSON 仓储的临时目录闭环。既有用例继续覆盖 JSON 往返、时间格式、未知/缺失/null 字段、引用校验、主文件/备份保存、提交前故障注入和显式恢复。已检查打包后的 --help（退出 0）及空 --data-dir（退出 2）；未启动 GUI、未验证完整业务闭环。DEV-04 曾于 18:55 被直接推送到 main，19:00 以 revert 撤销，随后经 PR #5 于 19:05 正常合并；该异常历史已如实记录，不回写共享历史。 本机受限环境默认用户临时目录不可清理，因此上述全量验证通过设置 Maven 进程及派生测试进程的 `TEMP`/`TMP` 指向仓库内 `.build-tools/surefire-temp` 完成；未修改测试源码或关闭测试。

2026-11-21 DEV-06 草稿整改：新增应用层 `EntryDraft`/`EntryDraftService`；仅在用户明确选择“保存”时将唯一草稿写入 `%LOCALAPPDATA%/StarFlow/draft.json`（或 `--data-dir` 指定目录），不做自动保存，不写入账本快照。启动进入记一笔时后台恢复；有草稿/未完成输入的退出与离开提示仅“保存”“不保存”，关闭提示取消操作；保存/删除失败停留原页。提交期间禁用表单，提交失败保留内容；提交成功后清理草稿，清理失败锁定二次提交并允许重试。新增后台线程、精确提示决策、重复提交/失败保留/空草稿恢复/清理失败等自动覆盖。`clean verify`：16 个测试类、138 个用例通过，0 失败、0 错误、0 跳过；Maven 构建成功。GUI 人工验收和非作者评审仍未完成。账单落盘与草稿清理的崩溃间隙由 DEV-07 冻结并验证幂等契约。
2026-11-28 DEV-07 成员 A 实现：新增 `DefaultBillService`、`DefaultMetadataService`、`DefaultMetadataUsageService`、`DefaultEntryService` 和启动异常边界；账单新增使用持久化 `submissionId` 幂等，编辑/删除/批量引用/元数据命令在提交门禁内校验 `baseRevision`；分类删除迁移引用、标签删除清理引用与偏好、默认分类保护、停用引用报告均已接入。`Bill` 增加唯一 `submissionId`，`Category`/`Tag` 移除 `sortOrder`，`Settings` 增加收入/支出默认分类字段，JSON 协议同步严格校验；启动只在主文件、备份、账本 tmp 和 recovery 证据均不存在时初始化；校验失败、读取状态不明或存在残留证据会停止启动。`clean verify`：26 个测试源文件、171 个用例通过，0 失败、0 错误、0 跳过；JAR/lib 打包成功，`--help` 退出 0，相对 `--data-dir` 退出 2。本阶段不包含 UI 与 GUI 验收事项。
2026-11-28 DEV-07 数据变更接线补漏：`App` 注册 `StarFlowWindow.dataChangedListener()`，窗口将提交线程通知异步调度到 EDT，保存最新快照并刷新当前页面提示；受控销毁时停用分发器并注销监听器，窗口关闭后到达的旧事件不会更新 Swing 组件。新增 EDT 分发、销毁后丢弃排队事件和销毁后拒绝新事件的测试。`clean verify`：27 个测试源文件、178 个用例通过，0 失败、0 错误、0 跳过；JAR/lib 打包成功。
2026-11-28 启动冒烟修复：实际 JAR 首次启动时发现系统时钟纳秒与 JSON 秒级精度不一致，导致初始账本写入后的回读校验失败并返回 STORAGE_WRITE_FAILED；`DefaultAppDataFactory` 统一将初始化时间截断到秒，并新增非整秒 Clock 的启动回归测试。实际 JAR 使用独立数据目录启动后成功创建 `data.json` 和“星记 StarFlow”窗口，窗口响应正常，发送关闭消息后进程正常退出。

2026-12-02 整改阶段 A 侧交接记录：G0 文档已推送；G1 共享契约与底座、G2 查询统计与图表、G3 FlatLaf 壳层与通用组件、G4 记一笔双栏与右栏概览、G5 `BillsPageState` 交接契约、G6 导入原子提交和 G7 单实例锁/启动恢复已合入 `feature/remediation-v12`。成员 A 的 G7 实现包含真实 `FileChannel.tryLock()`、锁冲突诊断、损坏主文件与有效备份恢复、双重损坏现场保护、版本过高拒绝，以及关闭窗口时等待后台写入后释放锁。当前 `clean verify`：262 个用例通过，0 失败、0 错误、3 个 headless 窗口测试跳过；进程级冒烟确认第二个实例退出码为 4。B 的账单页完整接线/双日历/导航轨/编辑弹层和 C 的 CSV 解析/映射/去重/预览仍由各自分支继续，不能据本记录标为已完成；1280×800、1440×900 GUI 人工验收也仍未完成。

## 14. 测试数据和验收标准

### 14.1 测试分层

| 层级 | 测试内容 | 工具/方式 |
|---|---|---|
| 领域单测 | 金额、日期、分桶、筛选、占比、引用校验 | JUnit，纯内存 |
| 应用单测 | 新增/编辑/删除、元数据联动、导入原子性 | 内存/故障仓储替身 |
| 文件集成测试 | UTF-8 JSON、备份、损坏恢复、写入失败 | 临时数据目录，不碰真实账本 |
| GUI 验收 | 导航、草稿、选择高亮、空态、错误、退出 | 固定样例人工操作 |
| 交付验收 | 环境、启动路径、依赖、重启恢复 | 另一台符合要求的机器 |

存储测试应能在“写 tmp、校验、备份、提交前”注入失败。单纯把目录设置只读不一定在所有系统有效，因此用文件操作抽象或可控故障注入验证路径，再补实际系统检查。

### 14.2 必测用例

| 编号 | 场景 | 断言 |
|---|---|---|
| MONEY-01 | 0.01、12、12.30 | 保存 1、1200、1230 分，显示两位小数 |
| MONEY-02 | 0、负值、12.345、NaN、超上限 | 拒绝且不清草稿 |
| META-01 | 切换分类、进入管理返回 | 标签和其他草稿字段保留 |
| META-02 | 分类/标签重命名 | 历史账单按 ID 显示新名称 |
| META-03 | 删除被引用分类（含内置分类） | 无合法替代项拒绝；合法时原子迁移并删除，失败全部回滚；重启不补回内置分类 |
| META-04 | 删除被引用标签时保存失败 | 标签和账单引用全部保持原样 |
| DATA-01 | 中文、引号、反斜杠、换行 | JSON 往返内容不变 |
| DATA-02 | 成功新增后重启 | 账单存在，来源和关联不变 |
| DATA-03 | 主文件损坏、备份有效 | 提示恢复，保留损坏原件 |
| DATA-04 | 主文件缺失但备份存在 | 不误初始化空账本 |
| DATA-05 | 高 schemaVersion | 不可写加载，不覆盖新数据 |
| DATA-06 | 写入失败、重复点击 | 不提前刷新成功；不重复生成账单 |
| DATA-07 | 偏好与账单修改接近发生 | 账单不被旧快照覆盖 |
| DATA-08 | 双实例 | 第二实例无法写同一目录 |
| DATE-01 | 2024 年全年 | 恰好 366 个真实日期，含 2 月 29 日 |
| DATE-02 | 月初/月末不完整周 | 每日只属于一个桶，范围并集恰好为该月 |
| DATE-03 | 跨年周 | 七日柱正确，日历年份切换有确定行为 |
| LINK-01 | 年视图月支出 2000，某日支出 100 | 对应月柱高亮 5%，列表仅该日 |
| LINK-02 | 年视图同日收入 1000/月收入 5000 | 对应月收入柱高亮 20%，与支出分别计算 |
| LINK-03 | 零值桶/空年 | 不出现 NaN、不绘制虚假金额 |
| LINK-04 | 月模式点其他月日格 | 自动切到该月并找到对应桶 |
| LINK-05 | 公共筛选与清选择 | 三处口径一致，清选择回当前周期 |
| LINK-06 | 连续快速筛选 | 旧后台结果不会覆盖最后一次筛选 |
| IMPORT-01 | 引号逗号、字段换行、BOM | 记录解析正确，不误增行 |
| IMPORT-02 | 不存在日期、未知类型、特殊交易 | 显示行级错误，不猜测入账 |
| IMPORT-03 | 重复文件及文件内重复 | 两种候选都提示，可选择保留合法重复 |
| IMPORT-04 | 预览后其他修改 | 提交复核并说明过期变化 |
| IMPORT-05 | 导入保存失败 | 无部分账单、无成功批次，预览保留 |
| IMPORT-06 | 100=80+5+15，重复10 | 计数等式成立，不重复累加重复数 |
| IMPORT-07 | 取消或零条导入 | 无新批次，无新账单 |
| UI-01 | 编辑后不符合旧筛选 | 返回原页并解释记录不可见原因 |
| UI-02 | 草稿存在时关闭/离开 | 标题“是否保存草稿”，按钮仅“保存”“不保存”；关闭弹窗取消原操作且草稿不变 |
| UI-03 | 草稿读取/保存/清理延迟或失败 | IO 不阻塞 EDT；失败不清空输入、不继续导航 |
| UI-04 | 草稿加载后修改并离开 | 保存覆盖同一个 `draft.json`；不保存删除唯一文件；下次进入恢复最终明确保存的版本 |
| UI-05 | 账单提交期间连点/修改表单 | 只调用一次提交服务，表单全部禁用；失败保留原值 |
| UI-06 | 账单已成功但草稿删除失败 | 明确报告账单成功、禁止再次提交、可重试清理 |

### 14.3 可手算的联动样例

建立一个独立测试账本：3 月 1 日收入 1000 元、支出 100 元；3 月 2 日收入 4000 元、支出 1900 元；其他日期无账单。所有记录先使用同一可兼容分类或分别使用明确收入/支出分类。

年模式 3 月柱应为收入 5000、支出 2000；点 3 月 1 日后，收入 20%、支出 5%，列表两笔。切周模式后该日非零柱高亮 100%。再加入不同分类和标签，确认筛选前后的总额可以人工计算核对。

该数据放在测试目录或显式演示账本，禁止在用户正常启动时自动混入。

## 15. 开发运行、版本管理与交付

### 15.1 工程建立后的 README 必须提供

- 精确 JDK 版本、GUI 与依赖版本，不写“安装最新版即可”。
- 获取代码、编译、测试、启动和打包命令。
- 默认数据位置与 `--data-dir` 使用方式。
- 实际支持的导入格式及脱敏样例。
- 主文件损坏时的恢复方式、如何找到备份。
- 已实现功能、已知限制、未实现扩展。

已采用 Maven Wrapper。根 README 提供 test、clean verify、exec:java 和打包后运行命令；版本由 pom.xml 与 Wrapper 固定。当前产物为主 JAR + lib，仍需 Java 21，不声称已完成 Windows 安装包或新机器验收。

### 15.2 Git 与协作

统一执行 [贡献流程](../CONTRIBUTING.md)、[开发规范](development-standards.md)与 [Git 协作规范](git-workflow.md)。使用 main + 短期任务分支，例如 feature/dev-04-json-storage；提交采用 type(scope): 简述，合并前至少一名非作者评审。代码/构建变更通过 Wrapper clean verify，UI 变更附人工验收；纯文档变更检查链接、命令与差异。共享实体和 DTO 先对齐再改，不复制类型解决冲突。

.gitignore 至少排除 target/build、IDE 个人配置、运行账本、备份、临时文件和日志。真实导出账单、个人路径和密钥不得提交。sample-data 与测试夹具只使用虚构内容。

根 .editorconfig 与 .gitattributes 约定编码、缩进与换行；[变更评审模板](templates/change-request.md)和[可选提交模板](templates/commit-message.txt)已提供。没有自动安装 Git 钩子、启用远端保护或 CI，也不自动修改成员的 Git 配置。

### 15.3 交付检查

- [ ] 三人均能从干净工程构建并运行。
- [ ] 运行目录变化不影响数据路径解析。
- [ ] 打包后仍能读取资源，用户数据写到可写目录。
- [ ] 账单、元数据、导入批次和偏好重启正确。
- [ ] 核心边界测试通过，错误提示可理解。
- [ ] 示例数据与真实账本明确隔离。
- [ ] README 的导入支持范围与代码一致。
- [ ] 在新环境完成“新增→分类标签→联动→编辑→导入→重启”演示。

## 16. data.json 协议样例

这是已确认首版字段基线对应的虚构 JSON 样例，不是真实账本。编解码器已按该字段基线实现，并严格检查 submissionId、默认分类字段及关联。当前无生产数据，schemaVersion 保持 1；旧开发期 sortOrder 协议不兼容。

```json
{
  "schemaVersion": 1,
  "savedAt": "2026-11-16T12:00:00",
  "bills": [
    {
      "id": "44444444-4444-4444-8444-444444444444",
      "submissionId": "99999999-9999-4999-8999-999999999991",
      "amountCent": 2850,
      "type": "EXPENSE",
      "occurredAt": "2026-11-15T12:10:00",
      "timePrecision": "SECOND",
      "merchantOrPurpose": "校园午餐",
      "categoryId": "11111111-1111-4111-8111-111111111111",
      "tagIds": ["22222222-2222-4222-8222-222222222222"],
      "paymentMethod": "WECHAT",
      "note": "与同学用餐",
      "source": "MANUAL",
      "importBatchId": null,
      "dedupKey": null,
      "createdAt": "2026-11-15T12:15:00",
      "updatedAt": "2026-11-15T12:15:00"
    },
    {
      "id": "55555555-5555-4555-8555-555555555555",
      "submissionId": "99999999-9999-4999-8999-999999999992",
      "amountCent": 1200,
      "type": "EXPENSE",
      "occurredAt": "2026-11-16T08:20:00",
      "timePrecision": "SECOND",
      "merchantOrPurpose": "校园早餐",
      "categoryId": "11111111-1111-4111-8111-111111111111",
      "tagIds": [],
      "paymentMethod": "ALIPAY",
      "note": "",
      "source": "ALIPAY",
      "importBatchId": "33333333-3333-4333-8333-333333333333",
      "dedupKey": null,
      "createdAt": "2026-11-16T11:59:00",
      "updatedAt": "2026-11-16T11:59:00"
    }
  ],
  "categories": [
    {
      "id": "11111111-1111-4111-8111-111111111111",
      "name": "餐饮",
      "scope": "EXPENSE",
      "iconKey": "utensils",
      "colorHex": "#B97559",
      "enabled": true,
      "builtIn": false,
      "createdAt": "2026-11-14T09:00:00",
      "updatedAt": "2026-11-14T09:00:00"
    },
    {
      "id": "11111111-1111-4111-8111-111111111113",
      "name": "默认分类",
      "scope": "BOTH",
      "iconKey": "inbox",
      "colorHex": "#777777",
      "enabled": true,
      "builtIn": true,
      "createdAt": "2026-11-14T09:00:00",
      "updatedAt": "2026-11-14T09:00:00"
    }
  ],
  "tags": [
    {
      "id": "22222222-2222-4222-8222-222222222222",
      "name": "校园生活",
      "colorHex": "#65846A",
      "enabled": true,
      "createdAt": "2026-11-14T09:00:00",
      "updatedAt": "2026-11-14T09:00:00"
    }
  ],
  "importBatches": [
    {
      "id": "33333333-3333-4333-8333-333333333333",
      "platform": "ALIPAY",
      "fileName": "demo-alipay.csv",
      "fileType": "CSV",
      "importedAt": "2026-11-16T11:59:00",
      "totalRows": 1,
      "acceptedRows": 1,
      "duplicateRows": 0,
      "invalidRows": 0,
      "skippedRows": 0,
      "status": "SUCCESS"
    }
  ],
  "settings": {
    "lastViewMode": "MONTH",
    "lastSelectedDate": "2026-11-16",
    "lastCalendarMetric": "EXPENSE",
    "lastCategoryId": null,
    "lastTagIds": [],
    "defaultIncomeCategoryId": "11111111-1111-4111-8111-111111111113",
    "defaultExpenseCategoryId": "11111111-1111-4111-8111-111111111113"
  }
}
```

该样例包含一个支出分类和一个 BOTH 默认分类，用于展示合法默认引用，不是完整首次启动配置。完整初始化按第 10 节提供收入/支出分类。

## 17. 当前进度与后续更新

### 17.1 真实状态

- 已确认：JDK 21、Swing/AWT、Windows、StarFlow、com.starflow、Maven/Wrapper、Jackson/CSV/JUnit，以及第 2.2 节业务规则。
- 已有：Maven 构建、Wrapper、Swing 导航/主题、AppPaths、Money、TimePrecision、可注入 Clock、9 个收支分类加 1 个 BOTH 默认分类、六实体与引用校验、AppSnapshot ID/submissionId 索引、严格 JSON 编解码与文件仓储及对应 JUnit 测试。
- 待明确：导入格式及特殊交易语义；真实 AI、Excel 扩展另行排期。页面视觉和交互细节已由 UI 规格 v1.2 与 Web 高保真原型覆盖，实施误差仍需逐页评审。
- 已提供：第一版线框图 SVG 源文件和 PNG 预览、Web 高保真原型、UI 与交互设计规格 v1.2。
- 待提供：脱敏微信/支付宝导出样本。
- 已定稿：[UI 与交互设计规格](design/starflow-ui-spec.md) v1.2，覆盖视觉 token、页面框架、记一笔双栏与标题区 AI、账单详细外层时间范围与双图表、热力图收支语义、导入四阶段、AI 占位、弹层、状态与回退方案；实施待排期。
- 原型目录：[frontend-prototype](design/frontend-prototype/README.md)，只作为视觉与交互参考，不作为 Java 已实现证据。
- 当前阶段：DEV-08、DEV-09、DEV-10 的旧分支已被 G1/G2 新契约覆盖，不再直接合并；B 从集成分支继续 DEV-11/G5，C 继续 G6 核心，A 的 G6 事务和 G7 已完成。
- 独立阶段：EXT-UI-01 为 DEV-07 后界面整改，不替代任何 DEV 编号；必须在 DEV-11 前完成，并作为 DEV-11 的前置验收条件。
- 进度说明：DEV-02 默认配置/Clock、DEV-03 实体/校验、DEV-04 JSON 编解码/文件仓储、DEV-05 提交协调器、DEV-06 草稿生命周期、DEV-07 账单/元数据业务与界面骨架均已完成。

本仓库未提供旧文档所称的整理前备份或报告目录，因此不保留失效链接。原开发文档迁移到 docs/development.md；Git 暂存区由用户管理，不自动暂存、提交或清除原有变更。实际开发以决策记录中的已确认项及后续冻结基线为准。

### 17.2 更新规则

完成任务后，在第 13 节记录状态和验证结果；改接口同时修改调用方、DTO 和相关用例；改字段同时修改模型、JSON 样例和迁移策略；改联动同时修改状态表、算法和验收数据。

不要只在文件末尾追加新结论而保留正文中的旧规则。任何“已实现”必须对应代码位置，任何“已验证”必须说明验证方式；待定功能继续明确标记，避免三个人依据不同版本开发。
