# 星记 StarFlow 全方面整改方案与冻结接口标准

> 状态：G0 文档已同步；待 B/C 评审签字（三人签字后进入 G1，不代表代码已实施）
>
> 适用基线：`origin/main@785ff31`（含 `docs/starflow-ui-spec@7112352` 文档、v1.2 UI 规格与 Web 高保真原型）
>
> 更新：2026-12-02
>
> 范围：成员 A（数据、业务、存储、装配、并发执行器与锁）、成员 B（FlatLaf + Swing 主界面、交互、通用组件与页面状态）、成员 C（查询、统计、图表自绘组件与导入算法），以及三人共同承担的联动、生命周期与交付验收。

## 1. 文档目的与约束边界

本方案用于把当前项目从“DEV-07 完成的业务、存储与页面骨架”推进到“与最新 Web 原型和 UI 规格 v1.2 对齐的完整桌面应用”，并作为 **A / B / C 三位成员独立并行整改的唯一接口与行为标准**。

本文解决：

- 统一文档、Web 原型、Java Swing（[FlatLaf](https://www.formdev.com/flatlaf/)）实现和 `dev-08` / `dev-09` / `dev-10` 分支之间的口径。
- 给出**可直接落码的 Java 接口、DTO、枚举、错误码、聚合口径、状态机、线程边界与回调契约**，避免三人各自发明临时类型。
- 对审计发现的全部 P0 / P1 问题以及开码前契约边界给出**已拍板的固定决策**，不留开放式“二选一”。
- 明确 A、B、C 的包级职责边界、G1 Stub 冻结策略、热点文件防冲突规范、自动测试与 GUI 验收清单。

本文不解决：

- 不替代 [开发文档](development.md)、[决策记录](decisions.md) 和 [UI 与交互设计规范](https://www.google.com/search?q=design/starflow-ui-spec.md) 的正式约束；发生变更时必须同步更新对应文档与代码。
- 不把 Web 原型变成 Java 运行时依赖。
- 不承诺真实 AI 模型接入、Excel（`.xls`/`.xlsx`）解析或跨会话交易号去重等未确认能力。

## 2. 整改基线与当前事实

### 2.1 当前仓库与分支事实

截至 2026-12-02：

- `origin/main`（`785ff31`）已合并 PR #17，包含 v1.2 UI 规格、Web 高保真原型（`docs/design/frontend-prototype/`）和 EXT-UI-01 阶段定义。
- DEV-01 至 DEV-07 已完成并合并入主线，覆盖账单/元数据服务、严格 JSON 仓储、提交协调器、独立草稿生命周期、EDT 数据变更分发及最小启动接线。
- 当前主线 Swing 尚不是 v1.2 最终页面：编辑账单仍跳转到记一笔表单，导入页为占位，账单详细缺少外层范围、双图表、多选筛选、5 种排序、日期分组和页面级日期导航轨，分类/标签管理为独立二级页。
- 远端特性分支现状：
  - `origin/feature/dev-08-query-dto`（`a81c78f`）：已实现旧版单值 `BillQuery`、`BillView`、`QueryService`、`DefaultQueryService`、`DateRange`。
  - `origin/feature/dev-09-period-buckets`（`6fdee8d`）：基于 DEV-08 实现了旧版 `PeriodBuckets`、`BucketTotal`、`DailyTotal`、`DayHighlight`、`AmountShare`、`StatisticsService`、`StatisticsContext`、`StatisticsView`。
  - `origin/feature/dev-10-chart-components`（`6fdee8d`）：当前与 `dev-09` 指向同一提交，尚未提交 Swing 图表组件实现。
- 上述三个分支尚未合并最新 `origin/main` 的原型与 v1.2 规格，且其查询/统计 DTO 仍按旧版单值筛选与无外层范围设计，需按本文第 5 章升级重构。
- G0 已同步清理旧文档口径：[development.md](development.md)（原型状态、标题区 AI、FlatLaf、热力图默认 TOTAL、兼容 Settings 与 `ui-preferences.json` 边界）、[decisions.md](decisions.md)（原型已提交、FlatLaf 已定选、默认 TOTAL）、[collaboration.md](collaboration.md)（已完成任务状态与 G0/G1 范围）、UI 规格（AI、主题与管理弹层口径）及 README。
- 当前工作区执行 `.\mvnw.cmd test`：227 个测试，224 通过、3 个 Swing 窗口测试因 headless 跳过、0 失败、0 错误。

### 2.2 唯一设计与实现口径

整改期间必须遵守：

1. 视觉、布局、键盘和交互细节以 [UI 与交互设计规范](https://www.google.com/search?q=design/starflow-ui-spec.md) 和 [Web 原型](https://www.google.com/search?q=design/frontend-prototype/README.md) 为准；**以下显式修正项以本文第 5 章为准**（如 §5.2.3 顶部 `outerSummary` 不受收支筛选归零）。
2. 业务行为、模型字段、命令、错误码和提交事务以 [开发文档](development.md)、[决策记录](decisions.md) 与本文第 5 章冻结契约为准。
3. Web 原型中的 `cat-dining`、`tag-campus`、`bill-*`、`BATCH-*` 是虚构展示标识；Java 领域模型继续严格使用标准 `UUID`。
4. Web 原型不读写 `data.json` / `draft.json`，不是 Java 后端，也不得作为正式页面实现证据。
5. 若规格、原型和本文契约发生冲突，先通过双人评审修订文档，不得在单个页面静默采用另一套规则。

### 2.3 不预置完成状态

本方案中的“新增”“改造”“补齐”均为计划动作。除非代码、自动测试、GUI 验收（如适用）与双人评审全部通过，否则不得标记为已完成。

## 3. 目标与成功标准

整改完成后必须同时满足：

- `1280×800` 与 `1440×900` 窗口（及 Windows `125%` / `150%` 系统缩放）下正常使用，无页面级横向溢出。
- 引入 [FlatLaf](https://www.formdev.com/flatlaf/) 与 [`flatlaf-extras`](https://github.com/JFormDesigner/FlatLaf/blob/main/flatlaf-extras/README.md) 作为 Swing 主题与 SVG 图标引擎，全局壳层、Windows 风格顶部栏、可折叠左侧三项导航、AI 占位、克制的 150–250ms 微动效和视觉 token 与 v1.2 对齐。
- 记一笔具备标题区 AI 占位、内容区双栏（中央表单独立滚动 + 右侧上下文栏 sticky）、标签式分类选择器、多选标签输入器、单日期日历与时间滚轮。
- 账单详细由同一份 `AppSnapshot` 和 `StatisticsService` 产出驱动外层摘要、双图表、公共筛选、5 种排序、日期分组列表和页面级日期导航轨，**UI 不存在第二套过滤/聚合算法**。
- 分类/标签管理统一采用居中管理弹层（不使用草稿）；删除账单提供影响摘要确认，删除当组最后一笔立即移除空日期组。
- 导入使用四阶段流程，自动识别列与人工确认失败项，支持单一勾选模型、行内修正与冲突批量决策，原子提交且保存失败无部分写入。
- 所有业务写入经应用服务与 `CommitCoordinator`；所有 UI 偏好与账单页多选视图记忆独立存于 `ui-preferences.json`，`data.json` 保持 `schemaVersion = 1` 不受污染。
- DEV-15 单实例锁、启动恢复矩阵界面与受控退出通过完整验收。

## 4. 审计结论与已拍板决策

### 4.1 已匹配且继续沿用的底座

| 范围 | 状态 | 主要证据 |
|---|---|---|
| 领域模型、UUID 引用、金额分单位（`long`）、日期/时间精度 | 已实现 | `domain.model`、`domain.validation` 及测试 |
| 严格 JSON、备份、临时文件回读和显式恢复 | 已实现 | `JacksonJsonCodec`、`JsonFileRepository` 及测试 |
| 提交协调器、保存后再安装快照、`revision + 1` | 已实现 | `CommitCoordinator`、`SnapshotStore` 及测试 |
| 账单新增/编辑/删除、`submissionId` 幂等、`baseRevision` 冲突 | 已实现 | `DefaultBillService` 及测试 |
| 分类/标签 CRUD、默认分类保护和引用迁移 | 已实现 | `DefaultMetadataService` 及测试 |
| 停用引用报告、单笔/批量清理、500 笔上限 | 已实现 | `DefaultMetadataUsageService`、`UpdateBillReferencesCommand` |
| 草稿独立保存、恢复、清理和失败保留 | 已实现 | `EntryDraftService`、`JsonEntryDraftStore`、`EntryView` |
| 旧账单保留原停用分类/标签 | 已实现 | `DefaultBillService`、`EntryView` 及测试 |
| 变更通知切回 EDT、销毁后丢弃旧事件 | 已实现 | `SwingDataChangedDispatcher` 及测试 |

### 4.2 P0 阻断问题（通过第 5 章契约一次性解决）

| 编号 | 问题 | 解决方式与主责 |
|---|---|---|
| P0-1 | DEV-08 `BillQuery` 为单值类型/分类，与 v1.2 多选筛选冲突 | 按 §5.1 升级为多选 `Set<BillType>` / `Set<UUID>`，并将双选收支规范化为空集（C 实现，A 评审） |
| P0-2 | `BillsView` 仍在 UI 内全量遍历账单，且记一笔右侧栏缺少汇总接口 | 按 §5.1–§5.2 由 C 提供统一 `QueryService` / `StatisticsService` 与 `EntryOverviewView`，B 删除 UI 本地计算 |
| P0-3 | DEV-09 `StatisticsContext`/`StatisticsView` 缺少外层范围、自动粒度 `DAY`、净收支热力图及 5 种排序，且保留旧 `temporaryType` | 按 §5.2 统一升级 `ChartGranularity`、`SelectionState`、`StatisticsContext`、`StatisticsView` 及裁剪不变式（C 实现，A+B 评审） |
| P0-4 | 导入页为占位，缺少四阶段预览、行内重校验、批量决策与原子提交服务 | 按 §5.6 冻结 `ImportService` 与完整 DTO（C 核心算法，A 原子提交审查，B 四阶段 UI） |
| P0-5 | 当前 Web 原型中顶部“收支结余”受收/支单选筛选影响会导致另一侧归零、结余为纯正/纯负数，三区域聚合口径需在接口层写死 | 坚定按 §5.2.3 固定三口径公式表：`outerSummary` 与 `buckets` 均使用 `query.withoutTypes()`（**显式修正当前 Web 原型的顶部塌缩问题**），仅 `calendarDays`/`list`/`subRangeSummary` 使用完整 `query` |

### 4.3 已拍板决策清单（含原 P1 项与开码前新增契约定案）

| 编号 | 问题 | 固定决策（所有成员按此执行） |
|---|---|---|
| P1-1 | 清理页允许空替代分类，但原分类停用时会拒绝 | 若选中账单的原分类已停用，`ReferenceCleanupView` 必须要求用户选择启用且兼容的替代分类（否则禁用提交并提示）；若原分类仍启用、仅标签停用，则允许保留原分类仅清理停用标签。`DefaultBillService.updateReferences` 校验规则保持不变。 |
| P1-2 | Web 的 `retainedDuplicateCount` / `duplicateSkippedCount` 不在 `ImportBatch` 中 | 不修改持久化实体 `ImportBatch`（保持 `schemaVersion = 1`），这两个字段连同 `latestOccurredDate` 放在 `ImportResult` DTO 中返回给结果页展示与跳转定位。 |
| P1-3 | UI 偏好、多选分类记忆与 `data.json.settings` 边界不清 | **统一迁入独立 `ui-preferences.json`**（§5.7）：`sidebarCollapsed`、`importAiEnabled` 以及账单详细页视图恢复偏好（`lastViewMode`、`lastSelectedDate`、`lastCalendarMetric`、`lastCategoryIds` 多选列表、`lastTagIds`）全部存入 `ui-preferences.json`，不污染账本 `revision`；`data.json.settings` 保持 `schemaVersion = 1` 结构不变，仅承载默认收支分类，**取消新增 `SettingsService`**。 |
| P1-4 | Swing 过期“尚未接入/等待 QueryService”文案 | 随对应阶段（G4/G5/G6）全部替换为正式状态或规范空态文案，G8 验收做全仓扫描清零。 |
| P1-5 | `BillQuery` 布尔组合规则与双选收支规范化未写入代码 | 同维度 OR（`types` / `categoryIds` / `tagIds`），不同维度 AND，空集合表示不限制；**`BillQuery` 紧凑构造器强制把 `types = {INCOME, EXPENSE}` 规范化为空集 `Set.of()`**，保证 `isUnfiltered()`、`hasPublicFilter`、`derivedCalendarMetric()` 与 UI“清除筛选”完全一致。 |
| P1-6 | 分类/标签管理采用二级页还是居中弹层 | 对齐 v1.2 Web 原型，从记一笔页与顶部失效引用横幅统一打开**居中管理弹层（`MetadataManagerDialog`）**，不再切走主页面；同时保留专用**失效引用清理弹层（`ReferenceCleanupView`）**承载单笔与最多 500 笔批量清理。 |
| P1-7 | 单日范围 `DAY` 粒度与现有 `ViewMode` 枚举冲突 | 保留 `domain.enums.ViewMode`（`YEAR / MONTH / WEEK`）不变以保证兼容；在 `domain.statistics` 新增 `ChartGranularity`（`YEAR / MONTH / WEEK / DAY`），手动覆盖只接受 `ViewMode`，`DAY` 仅在 `outerRange.dayCount() == 1` 时自动生成。 |
| P1-8 | Swing 自绘图表组件归属冲突 | 严格沿用 [collaboration.md](collaboration.md) 分工：**C 负责 `com.starflow.ui.component.statistics` 中的柱状图与全年热力点阵自绘组件及命中事件**；**B 负责 `BillsView` 布局集成、筛选栏、双日历、日期导航轨、编辑/删除弹层与页面状态**。 |
| P1-9 | 第三方 UI 主题库、图标库与微动效选型 | **正式引入 [FlatLaf](https://www.formdev.com/flatlaf/)（`com.formdev:flatlaf`）与 [`flatlaf-extras`](https://github.com/JFormDesigner/FlatLaf/blob/main/flatlaf-extras/README.md)（`com.formdev:flatlaf-extras`）**，Apache 2.0 协议。使用其原生 [Windows 10/11 Window Decorations](https://www.formdev.com/flatlaf/window-decorations/) 实现顶部栏、使用 [`FlatSVGIcon`](https://github.com/JFormDesigner/FlatLaf/blob/main/flatlaf-extras/src/main/java/com/formdev/flatlaf/extras/FlatSVGIcon.java) 加载 `src/main/resources/icons/` 下的 SVG 图标并按 `categoryColorHex` 动态换色、使用内置 `Animator` + `CubicBezierEasing` 实现 150–250ms 轻量微动效。 |
| P1-10 | 账单页首次初始化热力图默认模式与 `query.types` 映射 | 全新初始化统一对齐 Web 原型，默认 `TOTAL`（`query.types = Set.of()`），G0 同步清理旧文档中的默认 `EXPENSE` 口径；若 `ui-preferences.json` 恢复出历史 `INCOME`/`EXPENSE`，初始化时按 §5.4 规则同步回填 `query.types`，严禁分裂成两套状态。 |
| P1-11 | 裁剪后 `buckets` 的覆盖口径与旧 `StatisticsView` 不变式冲突 | 完全对齐 Web 原型：范围外桶剔除不加载；首尾部分重叠桶将其 `range` 裁剪为 `rawBucketRange ∩ effectiveOuter`；范围内零发生额桶保留占位（UI 画灰色小凸起）。替换旧 DEV-09 全周期覆盖校验，新不变式为“桶列表非空、相邻连续无重叠，且并集严格等于 `periodWindow.clippedRange`”。 |

### 4.4 明确不纳入本阶段交付（严禁误记为已完成）

- 真实 AI 大模型接入、API Key 设置或任何网络请求（记一笔 AI 输入与左侧 AI 建议为明确占位；导入 AI 增强通过 `AiCategoryAdvisor` 端口默认返回不可用并自动回退普通导入）。
- Excel（`.xls` / `.xlsx`）解析（导入选文件阶段显式拦截并提示暂不支持）。
- 重型全屏动画、毛玻璃模糊或复杂物理动效（FlatLaf 仅用于现代扁平基础样式、SVG 图标与 150–250ms 局部微动效）。
- 基于外部交易号的跨会话去重。
- 独立设置页专题（仅保留现有默认分类设置入口，最近账单条数固定默认 4 条）。

## 5. 冻结的共享契约与 Java 接口标准

> 本章所有包名、类名、枚举值、错误码、方法签名和线程规则均为 **A / B / C 共同遵守的唯一契约**。G1 冻结后，任何修改必须走专门短分支经双人评审先合入 `main` 并同步更新本文。

### 5.1 查询契约（`com.starflow.application.query`）

由 C 实现（升级 DEV-08 分支），A/B 评审。

```java
package com.starflow.application.query;

public record BillQuery(
    Set<BillType> types,
    Set<UUID> categoryIds,
    Set<UUID> tagIds,
    String keyword,
    UUID importBatchId) {

    public BillQuery {
        Set<BillType> safeTypes = Set.copyOf(Objects.requireNonNull(types));
        // 唯一规范形式：收入与支出同时选中等价于不限制，自动折叠为空集
        if (safeTypes.size() == BillType.values().length) {
            safeTypes = Set.of();
        }
        types = safeTypes;
        categoryIds = Set.copyOf(Objects.requireNonNull(categoryIds));
        tagIds = Set.copyOf(Objects.requireNonNull(tagIds));
        keyword = keyword == null ? "" : keyword.trim();
    }

    public static BillQuery none() {
        return new BillQuery(Set.of(), Set.of(), Set.of(), "", null);
    }

    public boolean isUnfiltered() {
        return types.isEmpty() && categoryIds.isEmpty() && tagIds.isEmpty()
            && keyword.isEmpty() && importBatchId == null;
    }

    /** 返回去掉 types 后的查询，供外层摘要与柱状图双柱使用，避免单选收/支后另一侧归零。 */
    public BillQuery withoutTypes() {
        return new BillQuery(Set.of(), categoryIds, tagIds, keyword, importBatchId);
    }

    /**
     * 唯一类型派生关系（图表 2 收/支/总切换与公共筛选 types 共享此唯一来源）：
     * types 仅含 INCOME -> INCOME；仅含 EXPENSE -> EXPENSE；空集 -> TOTAL。
     */
    public CalendarMetric derivedCalendarMetric() {
        if (types.size() == 1) {
            return types.contains(BillType.INCOME) ? CalendarMetric.INCOME : CalendarMetric.EXPENSE;
        }
        return CalendarMetric.TOTAL;
    }
}

public enum BillSortKey {
    OCCURRED_DESC, // occurredAt DESC -> createdAt DESC -> id ASC (默认)
    OCCURRED_ASC,  // occurredAt ASC  -> createdAt ASC  -> id ASC
    CREATED_DESC,  // createdAt DESC  -> occurredAt DESC -> id ASC
    AMOUNT_DESC,   // amountCent DESC -> occurredAt DESC -> id ASC
    AMOUNT_ASC;    // amountCent ASC  -> occurredAt DESC -> id ASC

    public boolean isFlatAmountSort() {
        return this == AMOUNT_DESC || this == AMOUNT_ASC;
    }
}

public record BillView(
    UUID id,
    LocalDateTime occurredAt,
    TimePrecision timePrecision,
    LocalDateTime createdAt,
    BillType type,
    long amountCent,
    String merchantOrPurpose,
    UUID categoryId,
    String categoryName,
    String categoryIconKey,      // 可空，映射 resources/icons/<key>.svg
    String categoryColorHex,
    boolean categoryEnabled,     // 用于列表标注“(停用)”
    List<UUID> tagIds,
    List<String> tagNames,       // 已按 DisplayNameOrder 排序
    PaymentMethod paymentMethod, // 可空
    String note,
    BillSource source,
    UUID importBatchId) {        // MANUAL 时为 null
}

public record DateGroupView(
    LocalDate date,
    List<BillView> bills,
    long expenseCent) {          // 供页面级日期导航轨悬停气泡展示；日期组标题本身不显示合计
}

public record ImportBatchSummaryView(
    UUID batchId,
    String fileName,
    BillSource platform,
    LocalDateTime importedAt,
    int acceptedRows,
    LocalDate latestOccurredDate) { // 可空（批次账单全部被删时为 null）
}

public interface QueryService {
    List<BillView> query(AppSnapshot snapshot, BillQuery query, DateRange range, BillSortKey sortKey);

    /** 返回按 importedAt DESC 排序的导入批次摘要列表，供账单页公共筛选栏“导入批次胶囊”使用。 */
    List<ImportBatchSummaryView> listImportBatches(AppSnapshot snapshot);
}
```

固定规则：

- `types`、`categoryIds`、`tagIds` 不可为 `null`、不可含 `null` 元素；空集合表示不限制；`types = {INCOME, EXPENSE}` 在构造时自动归一化为 `Set.of()`。
- 同一维度内取 **OR**，不同维度之间取 **AND**；`keyword` 忽略首尾空白与大小写，匹配 `merchantOrPurpose`、`note`、分类名和任意标签名。
- `BillView` 与 `ReferenceBillView` 均为只读展示 DTO，严禁作为修改入口；编辑账单时，B 必须通过 `SnapshotStore.current()` 按 `billId` 读取最新 `Bill` 与 `baseRevision`（若提交返回 `STALE_SNAPSHOT`，弹层提示快照已更新并提供刷新重新加载）。

### 5.2 统计、联动与记一笔右侧栏契约（`com.starflow.domain.statistics` & `com.starflow.application.statistics`）

由 C 实现（升级 DEV-09 分支），A/B 评审。

#### 5.2.1 领域值对象与裁剪不变式（`com.starflow.domain.statistics`）

```java
package com.starflow.domain.statistics;

public enum ChartGranularity {
    YEAR, MONTH, WEEK, DAY;

    public static ChartGranularity from(ViewMode mode);
    /**
     * 规格 §10.5 自动粒度：
     * 1 天 -> DAY ; 2..31 天 -> WEEK ; 32..365 天 -> MONTH ; >365 天 -> YEAR
     */
    public static ChartGranularity autoForSpanDays(long spanDays);
}

public record AmountSummary(long incomeCent, long expenseCent, long balanceCent) {
    public static AmountSummary of(long incomeCent, long expenseCent); // Math.subtractExact
}

public record PeriodWindow(
    ChartGranularity mode,
    DateRange rawRange,
    DateRange clippedRange,       // 与 effectiveOuterRange 取交集，必非空
    String title,                 // 如 "2026年11月"
    String navLabel,              // 如 "2026-11"、"2026"、"2026-11-24 ~ 11-30"
    boolean canStepPrev,          // rawRange.startInclusive().isAfter(outerStart)
    boolean canStepNext,          // rawRange.endExclusive().isBefore(outerEndExclusive)
    List<PeriodBucket> buckets) {
}
```

裁剪与校验不变式（替代旧 DEV-09 全周期覆盖断言）：

- 沿用 DEV-09 已实现的 `DateRange`（左闭右开）、`PeriodBucket`、`BucketTotal`、`DailyTotal`、`DayHighlight`、`AmountShare`、`StatisticsAmounts`。
- `PeriodBuckets.windowWithinOuter(ChartGranularity mode, LocalDate anchorDate, DateRange effectiveOuter)` 严格遵守：
  1. **范围外剔除**：完全落在 `effectiveOuter` 之外的桶直接丢弃，不出现在 `buckets` 中。
  2. **首尾取交集**：与 `effectiveOuter` 部分重叠的首尾桶，将其 `PeriodBucket.range` 裁剪为 `rawBucketRange ∩ effectiveOuter`，保证点击柱子生成的 `SelectionState.Bar.range` 永不越出外层范围。
  3. **范围内零值保留**：落在 `clippedRange` 内但无账单记录的桶必须保留为 `0` 值空桶（UI 绘制灰色小凸起占位），保证时间轴连续。
  4. **新不变式**：`buckets` 非空，相邻桶按时间严格连续无重叠，首桶 `start == clippedRange.startInclusive()`，尾桶 `end == clippedRange.endExclusive()`。

#### 5.2.2 选区、上下文与视图 DTO（`com.starflow.application.statistics`）

```java
package com.starflow.application.statistics;

/**
 * 账单详细页唯一图表选区。
 * v1.2 已废除旧版 Period.temporaryType；点击柱体直接修改 BillQuery.types，
 * 保证柱图、热力图收/支/总与公共筛选类型只有唯一状态来源。
 */
public sealed interface SelectionState {
    record None() implements SelectionState {}
    record Bar(String bucketKey, DateRange range) implements SelectionState {}
    record Day(LocalDate date) implements SelectionState {}
}

public record StatisticsContext(
    DateRange outerRange,           // 可空；null 表示全账本范围（最早账单日 ~ 今天）
    ViewMode granularityOverride,   // 可空；null 表示按外层跨度自动粒度
    LocalDate anchorDate,           // 必填；服务内部自动裁剪到 effectiveOuterRange
    BillQuery query,                // 必填；无筛选传 BillQuery.none()
    SelectionState selection,       // 可空；null 视为 None
    BillSortKey sortKey) {          // 可空；null 视为 OCCURRED_DESC
}

public record StatisticsView(
    long snapshotRevision,
    DateRange effectiveOuterRange,
    boolean customOuterRange,
    long spanDays,
    ChartGranularity autoGranularity,
    ChartGranularity effectiveGranularity,
    boolean autoGranularityActive,
    boolean singleDayForced,
    LocalDate clampedAnchorDate,
    int anchorYear,
    CalendarMetric derivedMetric,
    PeriodWindow periodWindow,
    AmountSummary outerSummary,           // 顶部摘要（口径见 §5.2.3）
    AmountSummary subRangeSummary,        // 列表上方“当前选中范围合计”
    List<BucketTotal> buckets,            // 图表 1 柱数据
    DateRange calendarRange,              // anchorYear 全年 365/366 天
    List<DailyTotal> calendarDays,        // 图表 2 全年每日数据（外层范围外均为 0）
    long calendarMaxMetricCent,           // INCOME/EXPENSE 模式强度分母
    long maxDailyNetIncomeCent,           // TOTAL 模式净收入绿阶分母
    long maxDailyNetExpenseCent,          // TOTAL 模式净支出红阶分母
    DateRange activeListRange,            // 当前列表实际日期范围
    List<BillView> list,                  // 已按 sortKey 排序
    List<DateGroupView> dateGroups,       // flatMode=true 时为空列表
    boolean flatMode,                     // sortKey.isFlatAmountSort()
    DayHighlight dayHighlight,            // 仅 selection 为 Day 时非空
    int rawPeriodCount,                   // 未叠加公共筛选时当前子周期原始账单数
    boolean hasPublicFilter,              // !query.isUnfiltered()
    boolean hasAnyActiveFilter) {         // hasPublicFilter || !(selection instanceof SelectionState.None)
}

/** 记一笔右侧上下文栏一次性只读视图（禁止 B 在 UI 遍历全量账单自行汇总）。 */
public record EntryOverviewView(
    long snapshotRevision,
    int year,
    int month,
    AmountSummary currentMonthSummary,    // 当月（today 所在自然月）总收入/总支出/结余
    List<Long> monthlyExpenseCents12,     // 当年 1..12 月每月支出分值（长度恒为 12，无记录月补 0L）
    List<BillView> recentBills) {         // 按 OCCURRED_DESC 取前 recentLimit 条（默认 4）
}

public interface StatisticsService {
    StatisticsView calculate(AppSnapshot snapshot, StatisticsContext context, LocalDate today);

    EntryOverviewView calculateEntryOverview(AppSnapshot snapshot, LocalDate today, int recentLimit);
}
```

#### 5.2.3 三区域精确聚合口径（严格禁止偏离）

| 区域 / 字段 | 使用的查询条件 | 使用的日期范围 | 设计原因 |
|---|---|---|---|
| `outerSummary`（顶部摘要） | `query.withoutTypes()` | `effectiveOuterRange` | 顶部摘要固定展示外层大盘收支与真实结余，不因点击单柱或切热力图收/支而把另一侧归零（**显式修正当前 Web 原型的塌缩问题**） |
| `buckets`（图表 1 双柱） | `query.withoutTypes()` | `periodWindow.clippedRange` | 保留收/支双柱高度（非选中侧淡化至低透明度），确保用户随时可点击另一侧柱切换筛选 |
| `calendarDays`（图表 2 热力点阵） | 完整 `query` | `effectiveOuterRange ∩ anchorYear` | 严格在外层范围与公共筛选内统计；外层范围外与未来日置灰禁用 |
| `list` / `dateGroups` / `subRangeSummary` | 完整 `query` | `activeListRange`（无选区=`periodWindow.clippedRange`，选柱=`Bar.range`，选日=`[date, date+1)`） | 列表与“当前选中范围合计”口径 100% 一致 |
| `dayHighlight`（日占比） | 完整 `query` 分子 / `buckets` 对应桶同类型分母 | `Day.date` 所属桶 | 收入/支出分别计算，分母为 0 返回 0.0；`DAY` 粒度下同日有值时占比为 1.0 |

#### 5.2.4 热力点阵着色规则（v1.2 固定标准）

- **INCOME 模式**：按 `day.incomeCent / calendarMaxMetricCent` 四档绿阶（`#CBEBD9`、`#8ED4AE`、`#4FB57F`、`#248A5B`）；0 值为 `#EAECEF`。图例：`收入低 -> 收入高`。
- **EXPENSE 模式**：按 `day.expenseCent / calendarMaxMetricCent` 四档红阶（`#FAD9D6`、`#F0ACA5`、`#E27E74`、`#D15B52`）；0 值为 `#EAECEF`。图例：`支出低 -> 支出高`。
- **TOTAL 模式（净收支双色阶，取代旧文档 `income+expense` 强度）**：
  - `incomeCent == 0 && expenseCent == 0`：无记录 `#EAECEF`。
  - `net = incomeCent - expenseCent > 0`：按 `net / maxDailyNetIncomeCent` 四档绿阶。
  - `net < 0`：按 `(-net) / maxDailyNetExpenseCent` 四档红阶。
  - `net == 0 && incomeCent > 0`（收支持平且有发生额）：固定石板蓝 `#7F8EA8`，独立于无记录色。
  - 图例：`无记录`、`净支出`（红 4 档）、`持平`（蓝）、`净收入`（绿 4 档）。
- 外层范围外与晚于 `today` 的日期：不可点击、低透明度弱化（`#F4F4F6`）。

### 5.3 元数据批量频次与引用明细契约（`com.starflow.application.metadata`）

由 A 在现有 `MetadataUsageService` 中补齐，供 B 的分类选择器按使用次数降序排序及删除确认弹层展示明细（禁止 B 在 UI 扫描全量账单）：

```java
public interface MetadataUsageService {
    /** CategoryUsage 须包含引用总数与受影响账单列表（List<ReferenceBillView>），供删除分类弹层展开查看。 */
    CategoryUsage categoryUsage(UUID categoryId);
    TagUsage tagUsage(UUID tagId);
    DisabledReferenceReport disabledReferenceReport();

    /** 一次性返回全部分类/标签当前被账单引用的次数，未被引用的项可省略（调用方按 0 处理）。 */
    Map<UUID, Integer> allCategoryUsageCounts();
    Map<UUID, Integer> allTagUsageCounts();
}
```

### 5.4 图表组件公开 API 与交互契约（`com.starflow.ui.component.statistics`）

由 C 实现两个纯 Swing 自绘面板组件，B 在 `BillsView` 中装配并统一维护 `BillsPageState`：

```java
package com.starflow.ui.component.statistics;

public interface OverviewBarChartListener {
    void onBarClicked(PeriodBucket bucket, BillType barType);
    void onGranularitySelected(ViewMode mode);
    void onAutoGranularityRequested();
    void onStepPeriod(int delta); // -1 上一周期, +1 下一周期
    void onClearSelectionRequested();
}

public interface AnnualHeatmapListener {
    void onDayClicked(LocalDate date);
    void onMetricSelected(CalendarMetric metric);
}

/** 图表 1：总览柱状图组件（继承 JPanel）。 */
public final class OverviewBarChartPanel extends JPanel {
    public OverviewBarChartPanel(OverviewBarChartListener listener);
    /** 必须在 EDT 调用；空桶绘制灰色小凸起占位。 */
    public void render(StatisticsView view, SelectionState selection);
}

/** 图表 2：全年每日消费热力点阵组件（继承 JPanel）；年份随 anchorDate 自动联动，不设独立切年按钮。 */
public final class AnnualHeatmapPanel extends JPanel {
    public AnnualHeatmapPanel(AnnualHeatmapListener listener);
    /** 必须在 EDT 调用。 */
    public void render(StatisticsView view, SelectionState selection);
}
```

- 两个组件只消费 `StatisticsView` 与 `SelectionState` 并重绘，不持有 `AppSnapshot`，不自行修改筛选或发起后台线程。
- 点击联动状态变更规则（由 B 的 `BillsView` 控制器统一执行）：
  - **点柱体 `(bucket, barType)`**：若当前已是同一 `bucket.key` 且 `query.types` 仅含 `barType`，则清除选区（`SelectionState.None`）并将 `query.types` 恢复为空集合（“总”）；否则设为 `SelectionState.Bar(bucket.key, bucket.range)` 并将 `query.types` 设为 `Set.of(barType)`。
  - **点热力图某日 `date`**：若当前已是 `SelectionState.Day(date)`，则清除选区；否则 `anchorDate = date` 且 `selection = SelectionState.Day(date)`（保留当前 `query.types`）。
  - **切换热力图 `metric`**：`INCOME -> Set.of(INCOME)`，`EXPENSE -> Set.of(EXPENSE)`，`TOTAL -> Set.of()`。

### 5.5 页面状态、后台执行器与统一错误码契约

#### 5.5.1 页面状态与双向返回上下文（`com.starflow.ui`）

由 B 实现，A/C 评审：

```java
package com.starflow.ui.bills;

public record BillsPageState(
    DateRange outerRange,           // 可空
    ViewMode granularityOverride,   // 可空
    LocalDate anchorDate,           // 必填
    BillQuery query,                // 必填
    BillSortKey sortKey,            // 必填
    SelectionState selection,       // 必填
    int scrollPosition,
    UUID selectedBillId) {          // 可空
}
```

```java
package com.starflow.ui.navigation;

public record NavigationReturnContext(
    PageId sourcePage,
    int scrollPosition,
    UUID expandedRecentBillId,      // 从记一笔最近账单跳转时非空
    BillsPageState billsPageState,  // 从账单页跳转时非空
    String focusTargetId) {         // 可空
}
```

- **双向返回上下文**：
  - 记一笔右栏点击“查看详情”或“编辑账单” -> 保存 `NavigationReturnContext(PageId.ENTRY, entryScrollTop, billId, null, ...)` -> 切到 `BILLS`（若目标账单在当前 `outerRange` 外则自动重置 `outerRange = null` 并定位 `anchorDate = billDate`），高亮目标行 2 秒（FlatLaf `Animator` 平滑渐隐）；若为编辑则同时打开居中编辑弹层；顶部显示返回上下文提示条“← 返回记一笔并恢复展开”，返回后恢复记一笔滚动位置与原位展开面板并刷新内容。
  - 账单详细页直接编辑账单 -> 居中弹层保存，不切页，保持当前滚动位置；保存后若不再符合当前筛选，顶部显示黄色提示条“账单已保存，但不符合当前筛选”，提供“查看该账单 / 清除筛选 / 关闭”。
- **异步查询防乱序**：`BillsView` 每次触发后台 `StatisticsService.calculate` 时递增 `long requestId`；回到 EDT 时仅当 `requestId == latestRequestId && view.snapshotRevision() == currentSnapshot.revision()` 才渲染，丢弃过期结果。

#### 5.5.2 统一后台任务执行器（`com.starflow.bootstrap`）

由 A 提供并在 `AppContext` 装配，彻底打通 B 的异步调用与 G7 的受控退出：

```java
package com.starflow.bootstrap;

public interface BackgroundTaskExecutor {
    /** 提交只读任务（查询、统计、文件解析）；完成后回调在 EDT 执行。 */
    <T> void submitRead(Callable<T> task, Consumer<T> onSuccessEdt, Consumer<Throwable> onErrorEdt);

    /** 提交写入任务（账单/元数据/导入/清理）；退出时必须等待全部写入任务完成。 */
    <T> void submitWrite(Callable<T> task, Consumer<T> onSuccessEdt, Consumer<Throwable> onErrorEdt);

    boolean hasPendingWrites();

    /** 受控退出阶段调用：拒绝新写入并等待在途写入完成，超时返回 false。 */
    boolean awaitWritesAndShutdown(Duration timeout);
}
```

#### 5.5.3 统一错误码汇总（`com.starflow.domain.error.ErrorCode`）

由 A 在 G1 统一补齐以下错误码，B 在 UI 层建立集中映射类 `ErrorMessageMapper` 负责翻译为中文用户提示（服务层严禁直接弹窗或硬编码 UI 文案）：

| 错误码 | 适用场景 | UI 统一处理动作 |
|---|---|---|
| `VALIDATION_ERROR` | 字段校验失败、零条可导入记录、停用分类清理未选替代项 | 行内或弹层顶部红字提示，阻止提交 |
| `STALE_SNAPSHOT` | 账单编辑/删除/清理时 `baseRevision` 过期 | 提示账本已更新，提供“刷新并重试” |
| `IMPORT_PREVIEW_STALE` | 导入提交前账本 `revision` 变化且去重/引用结果受影响 | 保留预览页并重算标记，提示用户复核后重新提交 |
| `UNSUPPORTED_FILE_TYPE` | 导入选入 `.xls`/`.xlsx` 或非 CSV 文件 | 阶段 1 拦截提示“暂不支持 Excel，请导出为 CSV” |
| `INSTANCE_LOCKED` | 启动时 `app.lock` 已被另一实例持有 | 弹出锁冲突提示框（显示数据目录路径）并安全退出 |
| `UNSUPPORTED_SCHEMA_VERSION` | `data.json` 的 `schemaVersion` 高于当前支持版本 | 拒绝可写加载，弹窗提示升级应用或切换数据目录 |

### 5.6 导入四阶段完整契约（`com.starflow.application.importing`）

由 C 实现解析/映射/校验/去重/预览，A 共同实现与评审原子提交，B 实现四阶段 UI。

```java
package com.starflow.application.importing;

public enum ImportFileType {
    CSV,
    UNSUPPORTED
}

public record ImportFileInfo(
    Path sourcePath,       // 仅运行期读取用，不持久化
    String fileName,       // 经 DomainChecks.requirePathFreeFileName 校验
    long fileSizeBytes,
    BillSource platform,   // WECHAT / ALIPAY / OTHER
    ImportFileType fileType) {
}

public record ImportColumnMapping(
    String dateCol,
    String amountCol,
    String typeCol,
    String purposeCol,
    String categoryCol,
    String paymentCol,
    String noteCol,
    String tagCol) {

    public boolean hasAllRequiredColumns() {
        return isPresent(dateCol) && isPresent(amountCol) && isPresent(typeCol);
    }
}

public record ParsedCsvPreview(
    ImportFileInfo fileInfo,
    List<String> headers,
    int totalDataRows,
    List<List<String>> sampleRows,      // 最多前 3 行脱敏样例
    ImportColumnMapping detectedMapping,
    Map<String, Boolean> autoRecognizedFlags) {
}

public enum ImportDecisionState {
    RESOLVED, // 分类已确定（自动采用或用户已确认）
    CONFLICT, // 文件原分类与 AI 候选冲突，需决策
    PENDING   // 无法自动确定分类，需指定分类
}

public record ImportRowDraft(
    String rowId,
    int rowNumber,                   // 1-based 原始业务行号
    List<String> rawCells,
    String dateText,
    String timeText,                 // 可空/空串表示 DATE 精度
    BillType type,                   // 无法识别时为 null
    String amountText,
    long parsedAmountCent,           // 无效时为 0
    String purpose,
    String note,
    PaymentMethod paymentMethod,     // 可空
    String fileCategoryName,
    UUID fileCategoryId,             // 可空
    UUID aiCategoryId,               // 可空
    UUID selectedCategoryId,         // 可空
    boolean userConfirmedCategory,
    ImportDecisionState decisionState,
    String decisionNote,
    boolean duplicate,
    String duplicateSource,          // "" / "与账本已有记录疑似重复" / "与本文件前序行疑似重复"
    boolean invalid,
    String invalidReason,
    boolean explicitlySkippedInvalid,
    boolean selected) {              // 单一勾选模型
}

/** 阶段 3 顶部状态统计与提交门禁只读汇总（禁止 B 在 UI 自行遍历 rows 重复计算）。 */
public record ImportSessionSummary(
    int totalRows,
    int selectedValidRows,
    int conflictRows,
    int pendingRows,
    int duplicateRows,
    int invalidRows,
    int selectedInvalidRows,
    boolean canCommit,
    String commitBlockReason) {      // canCommit=true 时为空串
}

public record ImportSession(
    UUID sessionId,
    long baseRevision,
    ImportFileInfo fileInfo,
    ImportColumnMapping mapping,
    boolean aiRequested,
    boolean aiEffective,
    String aiFallbackReason,         // AI 不可用时非空
    List<ImportRowDraft> rows,
    ImportSessionSummary summary) {
}

/** 行内编辑采用整行目标值语义（调用方基于当前 ImportRowDraft 构造目标值，避免部分字段覆盖歧义）。 */
public record ImportRowEditCommand(
    String rowId,
    String dateText,
    BillType type,                   // 可空；支持行内修正无法识别的收支类型
    String amountText,
    String purpose,
    UUID selectedCategoryId,         // 可空（清空为 PENDING）
    boolean selected) {              // 目标勾选状态
}

public enum ImportBatchDecisionType {
    USE_FILE,        // 作用于全部未解决的 CONFLICT 行
    USE_AI,          // 作用于全部未解决的 CONFLICT 行（仅 aiEffective=true 时可用）
    ASSIGN_CATEGORY, // 作用于全部未解决的 CONFLICT 与 PENDING 行
    USE_DEFAULT,     // 按行 type 分配对应默认分类，作用于全部未解决的 CONFLICT 与 PENDING 行
    SKIP_INVALID     // 作用于全部 invalid 行：置 explicitlySkippedInvalid=true 且 selected=false
}

public record ImportBatchDecisionCommand(
    ImportBatchDecisionType type,
    UUID targetCategoryId) {         // 仅 ASSIGN_CATEGORY 时必填
}

public record ImportCommitCommand(
    UUID sessionId,
    long baseRevision,
    ImportFileInfo fileInfo,
    List<ImportRowDraft> finalRows) {
}

public record ImportResult(
    ImportBatch batch,
    int retainedDuplicateCount,      // 疑似重复但被用户明确保留并写入的笔数
    int duplicateSkippedCount,       // 疑似重复且被跳过的笔数
    LocalDate latestOccurredDate) {  // 该批次成功写入账单中的最新发生日，供“查看导入批次”定位
}

/** AI 分类候选端口；V1.0 默认装配 UnavailableAiCategoryAdvisor（不联网、不伪造结果、自动回退普通导入）。 */
public interface AiCategoryAdvisor {
    boolean isAvailable();
    String unavailableReason();
    Optional<UUID> suggestCategory(String purpose, BillType type, List<Category> enabledCategories);
}

public interface ImportService {
    Result<ParsedCsvPreview> inspectFile(Path filePath, BillSource platform);
    Result<ImportSession> buildPreview(AppSnapshot snapshot, ParsedCsvPreview parsed,
                                       ImportColumnMapping confirmedMapping, boolean aiEnabled);
    ImportSession updateRow(AppSnapshot snapshot, ImportSession session, ImportRowEditCommand edit);
    ImportSession applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                     ImportBatchDecisionCommand decision);
    Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command);
}
```

导入解析、去重与提交固定约束：

- **编码与平台脏数据**：自动探测 UTF-8（含 BOM）与 GBK（兼容微信/支付宝 Windows 导出 CSV）；自动跳过微信/支付宝账单正文表头前的元数据说明行；金额解析自动剥离 `¥`/`￥` 与千分位逗号；“不计收支 / 中性交易”行标为 `type = null`、`invalid = true`、`selected = false`（附明晰原因“中性交易/不计收支”），用户可一键 `SKIP_INVALID` 或行内指定收支类型修复。
- **结构化指纹 `dedupKey`**：仅对有效行（`!invalid`）计算 `dedupKey` 与执行重复检测（`invalid` 行固定 `duplicate = false`、`duplicateSource = ""`）；使用 SHA-256（小写 64 位十六进制），固定拼接归一化字段：`date(yyyy-MM-dd) + "|" + time(HH:mm 或 "") + "|" + type.name() + "|" + amountCent + "|" + normalizedPurpose(去首尾空白并转小写)`。
- **提交前校验**：无未解决的 `CONFLICT`/`PENDING` 行、无已勾选的 `invalid` 行、选中有效行 `acceptedRows > 0`（否则返回 `VALIDATION_ERROR` 提示“没有可导入记录”）。所有校验逻辑与 `ImportSessionSummary.canCommit` 严格同源。
- **`baseRevision` 校验**：若账本快照已变化，重新执行重复与引用校验；若结果变化返回 `ErrorCode.IMPORT_PREVIEW_STALE`，不得静默改勾选。
- **原子提交**：所有选中有效行各生成新 `UUID` 与唯一 `submissionId = UUID.randomUUID()`，连同新建 `ImportBatch` 在单次 `CommitCoordinator` 事务内写入；只保存一次，`revision + 1`。
- **计数等式**：严格满足 `totalRows = acceptedRows + skippedRows + invalidRows`，`duplicateRows = retainedDuplicateCount + duplicateSkippedCount <= acceptedRows + skippedRows`。

### 5.7 `ui-preferences.json` 与 `data.json.settings` 边界契约

由 A 实现路径与存储端口，B 接入窗口、账单页与导入开关：

- \[suspicious link removed\] 新增 `public Path uiPreferencesFile()` -> `<data-dir>/ui-preferences.json`。
- 新增 `com.starflow.application.preferences`：

```java
package com.starflow.application.preferences;

public record UiPreferences(
    boolean sidebarCollapsed,
    boolean importAiEnabled,
    ViewMode lastViewMode,              // 可空，null 表示自动粒度
    LocalDate lastSelectedDate,         // 可空，null 表示 today
    CalendarMetric lastCalendarMetric,  // 默认 TOTAL，对应 query.types = Set.of()
    List<UUID> lastCategoryIds,         // 完整记忆账单页多选分类，不可为 null
    List<UUID> lastTagIds) {            // 完整记忆账单页多选标签，不可为 null

    public UiPreferences {
        lastCalendarMetric = lastCalendarMetric == null ? CalendarMetric.TOTAL : lastCalendarMetric;
        lastCategoryIds = lastCategoryIds == null ? List.of() : List.copyOf(lastCategoryIds);
        lastTagIds = lastTagIds == null ? List.of() : List.copyOf(lastTagIds);
    }

    public static UiPreferences defaults() {
        return new UiPreferences(false, false, null, null, CalendarMetric.TOTAL, List.of(), List.of());
    }
}

public interface UiPreferencesStore {
    /** 不存在或损坏时回退 defaults()，绝不阻塞启动。 */
    UiPreferences load();

    /** 同目录 tmp 原子替换，不修改 data.json 及账本 revision。 */
    Result<Void> save(UiPreferences preferences);
}
```

- **边界规则**：
  - `data.json.settings`（`schemaVersion = 1`）保持结构完全不变，继续仅用于 `defaultIncomeCategoryId` / `defaultExpenseCategoryId`（通过 `MetadataService.setDefaultCategories` 修改）。
  - 账单详细页离开或受控退出时，B 直接通过 `UiPreferencesStore.save(...)` 合并落盘，**不在每次点击图表时写盘**，且**不再新增 `SettingsService`**。
  - 账单详细页初始化恢复 `UiPreferences` 时，自动忽略在当前 `AppSnapshot` 中已不存在（已删除）的 `categoryId` / `tagId`；已停用但仍存在的分类/标签保留恢复，便于查看历史账单。

### 5.8 DEV-15 单实例锁与启动恢复契约（`com.starflow.bootstrap`）

由 A 主导锁与恢复编排，B 配合异常诊断弹窗：

```java
package com.starflow.bootstrap;

public interface InstanceLock extends AutoCloseable {
    /** 先于一切可写数据访问获取 <data-dir>/app.lock 的真实 FileChannel.tryLock()。 */
    Result<Void> acquire();
    @Override
    void close();
}

public sealed interface StartupDiagnosis {
    record Ready(AppContext context) implements StartupDiagnosis {}
    record BackupRecoverable(Path mainFile, Path backupFile,
                             LocalDateTime backupSavedAt, String reason) implements StartupDiagnosis {}
    record CorruptedUnrecoverable(String reason, Path dataDir) implements StartupDiagnosis {}
    record UnsupportedVersion(int foundVersion, int supportedVersion) implements StartupDiagnosis {}
    record InstanceLocked(Path lockFile) implements StartupDiagnosis {}
}

public interface StartupRecoveryService {
    /** 先获取 InstanceLock 再诊断；若返回需人工恢复的诊断态，锁在恢复弹窗期间保持持有。 */
    StartupDiagnosis diagnoseAndBoot(AppPaths paths);

    /** 用户确认恢复备份：先归档损坏主文件至 recovery/data-corrupted-yyyyMMdd-HHmmss.json，再恢复备份并将锁移交 AppContext。 */
    Result<AppContext> recoverFromBackup(AppPaths paths);

    /** 主文件与备份双损坏且用户显式选择新建空白账本时调用（先归档现场至 recovery/，绝不直接覆盖，并将锁移交 AppContext）。 */
    Result<AppContext> archiveAndInitializeFresh(AppPaths paths);

    /** 用户在恢复诊断弹窗选择“退出”时调用，安全释放诊断阶段持有的 InstanceLock。 */
    void abortAndReleaseLock();
}
```

- 恢复界面严格遵守 [development.md](development.md) §10.5 恢复矩阵：主文件损坏且备份有效时展示备份时间与可能缺失最近修改的说明，经用户明确确认后调用 `recoverFromBackup`；仅残留 `tmp` 时不自动选“最新”。

### 5.9 `AppContext` 装配扩充清单（`com.starflow.bootstrap`）

由 A 统一维护 \[suspicious link removed\]，在现有字段基础上按阶段补齐：

- `BackgroundTaskExecutor backgroundTaskExecutor`（G1）
- `UiPreferencesStore uiPreferencesStore`（G1）
- `QueryService queryService`（G1 Stub -> G2 正式实现）
- `StatisticsService statisticsService`（G1 Stub -> G2 正式实现）
- `ImportService importService`（G1 Stub -> G6 正式实现）
- `InstanceLock instanceLock`（G7）

## 6. 全页面与组件整改清单

> **防冲突规定**：本清单仅作验收基准，**禁止三人在特性分支中直接修改本节 `[ ]` 勾选状态**；日常任务拆为 GitHub Issue 追踪，仅在各阶段（G1–G8）合入 `main` 后由阶段主责统一回填。

### 6.1 全局壳层与 FlatLaf 主题底座（主责 B）

- [ ] `pom.xml` 引入 `com.formdev:flatlaf` 与 `com.formdev:flatlaf-extras`；`ThemeManager` 严格按 `FlatLaf.registerCustomDefaultsSource(...)` -> `FlatLightLaf.setup()` -> 创建 UI 顺序初始化。
- [ ] Windows 风格顶部栏（基于 FlatLaf Window Decorations：`— □ ×`、保留系统拖动与贴边吸附），品牌星点与尾迹只出现在顶部栏。
- [ ] 左侧三项主导航（记一笔、账单详细、导入账单）和内部折叠/展开按钮（180ms `Animator` 宽度过渡），折叠态保留当前页/筛选/滚动位置/右栏状态，偏好持久化至 `ui-preferences.json`。
- [ ] 左侧底部“AI 建议 / 后续功能”占位：展开态点击弹说明框；折叠态悬停 150ms 向右滑出面板（离开 200ms 收起，支持键盘聚焦与点击固定）。
- [ ] 全局失效引用悬浮横幅（展示受影响账单数、停用分类/标签数，可本次运行期关闭，重启仍存在则再提示；点击可进管理或专用清理弹层）。
- [ ] 统一视觉 token（[starflow-ui-spec.md](https://www.google.com/search?q=design/starflow-ui-spec.md) §3）、`FlatSVGIcon` 图标资源与按分类色动态着色、3px 品牌蓝焦点环、顶部 3 秒轻提示（淡入淡出、悬停暂停）、modal/popover 与 Esc 逐层关闭、集中式 `ErrorMessageMapper`。
- [ ] `1280×800` 与 `1440×900`（含 Windows `125%` / `150%` 缩放）人工截图验收，无页面级横向溢出。

### 6.2 记一笔（主责 B，数据接口由 C/A 提供）

- [ ] 标题区 AI 自然语言输入（固定唯一占位提示文案：`“当前为交互占位，尚未接入真实 AI 模型”`，不发起网络请求，不覆盖左侧栏，聚焦金额框时收起）。
- [ ] 内容区双栏：中央表单独立滚动 + 底部保存操作栏仅归属中央表单；右侧上下文内容区 sticky。
- [ ] 字段完整顺序：支出/收入分段（方向键切换） -> 大字号等宽金额 -> 用途 -> 标签式分类选择器 -> 发生日期日历 -> 可选时间滚轮（清除显示“仅日期”，不显示 `00:00`） -> 多选标签输入器（IME 组合保护/250ms 回退，最多 10 个） -> 支付方式（`PaymentMethod` + 未指定） -> 备注（500 字计数）。
- [ ] 切换收支导致分类不兼容时清空分类并弹出顶部 3 秒轻提示。
- [ ] 分类/标签选择器按 `MetadataUsageService.allCategoryUsageCounts()` 频次降序（同次按中文 Collator），支持搜索高亮、内联创建浮层（预填搜索词、默认图标/颜色调色板、自动选中）、同名停用项拦截并引导管理。
- [ ] 右侧上下文栏消费 `EntryOverviewView`：本月概览、1–12 月支出迷你柱图、最近 4 条只读账单。
- [ ] 最近账单原位浮层展开（右栏内居中、不覆盖锚点首行、不推挤其他行、不向左侵入表单），仅提供“查看详情”和“编辑账单”，不提供删除。
- [ ] 草稿状态胶囊（未保存 / 草稿已保存 / 最近保存成功 / 保存失败）、离开/关闭时“保存 / 不保存”确认；新增成功后清空金额/用途/备注/标签，保留日期与收支类型；提交成功但草稿清理失败时锁住重复提交并支持重试清理。

### 6.3 账单详细（B 主页面，C 主图表自绘组件与统计服务）

- [ ] 双向返回上下文（从记一笔最近账单跳转来时展示“← 返回记一笔并恢复展开”）。
- [ ] 外层时间范围控件（居中一体化双日历：年月可编辑、固定 6 行高度、丝带圆角连接、反向选择清空双端点并提示、草稿态须点“应用日期范围”生效、支持清空回全范围）与顶部外层收支结余摘要（严格按 §5.2.3 不受收支单选归零）。
- [ ] 图表 1（C 实现 `OverviewBarChartPanel`）：总览柱状图、右上角 `自动` 标记 + `年/月/周` 切换（单日强制 `DAY` 并禁用切换）、底部居中 `< 周期 >` 导航（到达外层端点变灰禁用不隐藏）、范围内零值柱灰色小凸起占位、柱体点击同步写入唯一 `query.types`、单日选中柱内占比高亮。
- [ ] 图表 2（C 实现 `AnnualHeatmapPanel`）：全年每日消费热力点阵（年份随 `anchorDate` 联动）、右上角 `收/支/总` 与公共筛选 `types` 共享唯一状态、总模式采用净支出红/持平蓝/净收入绿图例、悬停展示日期/收入/支出/净额、点击日期移动锚点并筛选当天。
- [ ] 公共筛选栏：类型多选（全选自动归并为空集）、复用分类多选（无创建）、复用标签多选（无创建）、导入批次胶囊筛选（消费 `QueryService.listImportBatches`）、关键词搜索（IME 保护）、“清除筛选”（不清外层时间范围）。
- [ ] 5 种排序下拉（时间排序保持日期分组；金额排序自动切普通列表并提示“按金额排序时不按日期分组”） + 列表上方“当前选中范围合计”。
- [ ] 日期分组列表（标题只显完整日期、相对日与笔数，不显金额合计；未知时间显示“未记录时间”；区分“当前周期还没有账单”与“没有符合筛选的账单”）。
- [ ] 页面级无背景日期导航轨（固定右缘、月份分隔、悬停气泡、点击定位高亮 2 秒且不改筛选、与整页滚动双向同步；若 Swing 效果不稳定按规格 §15 回退垂直进度条）。
- [ ] 居中编辑账单弹层（按 `billId` 读最新 `AppSnapshot` 与 `baseRevision`，无草稿，未保存修改关闭询问“继续编辑 / 放弃修改”，允许保留原停用项，遇到 `STALE_SNAPSHOT` 提示刷新，保存后保持滚动位置，不符合筛选时顶部明确提示并可查看/清除筛选）。
- [ ] 账单删除流程（每行删除按钮 -> 影响摘要确认弹层 -> `DeleteBillCommand` 携带 `baseRevision` -> 成功后重算全部图表、删除当组最后一条立即移除空日期组）。

### 6.4 导入账单（C 核心算法，A 原子提交审查，B 四阶段 UI）

- [ ] 顶部四阶段步骤条 + 1–3 阶段“取消导入”（提交期间不可取消，等待结果）。
- [ ] 阶段 1 选文件：支付宝/微信来源切换、拖入或选择 `.csv`、拦截 `.xls`/`.xlsx`（`UNSUPPORTED_FILE_TYPE`）；选中后**完全隐藏拖入区**，改显文件信息卡（文件名、大小、来源、移除、继续）。
- [ ] 阶段 2 确认导入信息：展示系统自动识别结果（成功项打勾，必填失败项高亮“需要确认”供人工选列）、前 3 行脱敏样例、胶囊滑块式 AI 增强开关（记住上次选择于 `ui-preferences.json`，新用户默认关闭；V1.0 不可用时自动回退普通导入并明示原因）。
- [ ] 阶段 3 逐行预览与处理：单一主状态区（直接消费 `ImportSession.summary()` 展示 Tab 计数与提交门禁）、单一勾选模型、精简 6 列（选择、日期、金额、用途、分类、状态）+ 可展开详情（收支、时间、支付方式、备注、分类对比、原始行号）、行内修正日期/收支类型/金额/用途实时重校验、冲突与待决策行批量处理、无效行批量跳过、疑似重复默认不选但可明确保留。
- [ ] 提交校验：依据 `ImportSessionSummary.canCommit` 门禁阻止非法提交；账本 revision 变化返回 `IMPORT_PREVIEW_STALE` 刷新复核；保存失败零部分写入且保留预览。
- [ ] 阶段 4 结果页：展示成功写入、疑似重复跳过/总跳过、无效行跳过、用户保留重复及计数等式校验；提供“查看导入批次”（携带 `importBatchId` 与 `ImportResult.latestOccurredDate` 跳转账单详细并定位）、“继续导入”、“返回账单详细”。

### 6.5 分类/标签管理与失效引用清理（主责 B，服务由 A 提供）

- [ ] 居中 `MetadataManagerDialog`（分类 / 标签双 Tab，按中文 Collator 稳定排序，启用与停用同序列展示，附引用数与停用标记）。
- [ ] 支持新增、改名、修改范围（范围收窄不兼容历史账单时拒绝）、启用/停用（默认分类禁止停用/删除）、设置默认收入/支出分类（`setDefaultCategories` 原子保存）。
- [ ] 删除分类确认弹层（消费 `CategoryUsage` 显示引用数与可展开影响账单清单，有引用时默认按类型迁移至默认分类，支持改选启用且兼容替代项）；删除标签确认弹层（原子清除全部账单引用）。
- [ ] 关闭管理弹层后立即刷新所有选择器与记一笔表单（若原选分类/标签已停用或删除则清空对应项并轻提示，不丢其他字段）。
- [ ] 保留并美化专用 `ReferenceCleanupView` 清理弹层：单笔即时提交 + 多笔最多 500 笔一次提交；遵循 P1-1 固定规则（原分类停用时强制选择启用且兼容替代分类）。

### 6.6 DEV-15 生命周期、锁与异常恢复（A 主导，B 配合界面）

- [ ] 启动顺序：解析 `AppPaths` -> `StartupRecoveryService.diagnoseAndBoot`（内部先获取 `InstanceLock`） -> 检查主文件/备份/tmp/recovery -> 有效加载或首次初始化 / 进入恢复诊断界面。
- [ ] 恢复诊断弹窗覆盖：锁冲突（`InstanceLocked`）、主文件损坏且备份有效（展示备份时间与缺损风险，确认后调用 `recoverFromBackup` 归档原件至 `recovery/` 并恢复）、主文件与备份双损坏（保留现场、提供重试/退出/显式调用 `archiveAndInitializeFresh` 新建）、版本过高拒绝可写加载（`UnsupportedVersion`）。
- [ ] 受控退出：先执行记一笔草稿离开拦截 -> 调用 `BackgroundTaskExecutor.awaitWritesAndShutdown` 等待全部后台写入完成 -> 落盘 `UiPreferencesStore` -> 注销 EDT 监听器 -> 释放 `InstanceLock` 并退出。

## 7. 角色分工、并行规范与交叉评审

### 7.1 角色分工

| 角色 | 账号 | 主责范围与写入包 | 明确不承担 |
|---|---|---|---|
| **成员 A：数据与业务** | `@CharOvO` | `domain.model`、`domain.validation`、`domain.error`、`application.bill/metadata/commit/preferences`、`infrastructure.persistence`、`bootstrap`（含 `AppContext`、`AppPaths`、`BackgroundTaskExecutor`、`InstanceLock`、`StartupRecoveryService`）；导入原子提交审查 | 不在 UI 写临时查询；不把 Web 展示字段塞进持久化实体 |
| **成员 B：主界面与交互** | `@qwxy319` | `ui`（除 `ui.component.statistics` 外全部页面、FlatLaf 主题与 `ThemeManager`、SVG 图标资源、壳层、通用选择器/日历/轮盘/弹层、导航与返回上下文、`BillsPageState`、`ErrorMessageMapper`、恢复诊断弹窗） | 不在 UI 自行过滤全量账单或计算统计金额/分桶/重复指纹/导入汇总 |
| **成员 C：统计、图表与导入** | `@rogel-stone` | `domain.statistics`、`application.query`、`application.statistics`、`application.importing`、`infrastructure.importer`、`ui.component.statistics`（`OverviewBarChartPanel` 与 `AnnualHeatmapPanel`） | 不直接写 `data.json`；不在图表组件内持有页面导航或筛选副本 |

### 7.2 三人独立并行开发铁律

1. **G1 冻结“接口 + 最小 Stub”再分叉**：G1 结束合入 `main` 并打基线标签 `g1-contracts-frozen` 时，必须同时包含第 5 章全部接口/DTO、`pom.xml` 的 FlatLaf 依赖、`BackgroundTaskExecutor` 与 `UiPreferencesStore` 最小可用实现，以及 `QueryService` / `StatisticsService` / `ImportService` 的内存 Stub，确保 B 在 G3/G4 无需等待 C 的算法进度即可独立编译运行。
2. **热点文件单点变更**：`pom.xml`、`AppContext.java`、`ErrorCode.java`、`ThemeManager.java` 与第 5 章共享 DTO 严禁在个人功能分支中顺手修改；确需调整时单开 `chore/contract-update` 短分支，经双人评审先合入 `main`，其余两人再同步合入。
3. **跨层线程边界**：A 与 C 的所有服务方法保持**同步、无 Swing 依赖、纯数据返回**（错误一律通过 `Result<T>` + `ErrorCode` 返回）；B 的所有 Swing 更新与图表 `render(...)` 严格在 **EDT** 执行，所有耗时读写/计算统一走 `BackgroundTaskExecutor`。
4. **错误文案集中管理**：服务层只传 `ErrorCode` 与必要上下文参数，B 在 UI 层维护统一的 `ErrorMessageMapper` 输出中文提示。
5. **PR 验收门槛与防文档冲突**：后端/算法 PR 必附 `.\mvnw.cmd test` 全绿日志；UI PR 必附 `1280×800` 与 `1440×900` 截图；日常进度在 GitHub Issue 追踪，不在特性分支改 `remediation-plan.md` 第 6 章复选框。

### 7.3 必须双人评审的变更

1. 领域实体、枚举、`Settings`、JSON 结构与 `schemaVersion`（A+C）。
2. 第 5 章全部共享契约：查询、统计、图表回调、UI 偏好、执行器与返回上下文（A+B+C）。
3. 事务提交、`revision` 校验、批量引用清理与导入原子提交（A+C）。
4. 跨页返回上下文、草稿崩溃幂等、单实例锁与启动恢复矩阵（A+B）。
5. 账单详细页与导入预览页是否存在第二套本地过滤/聚合/校验算法（B+C）。

## 8. 实施阶段、分支整合与出口条件

### 8.1 分支整合策略（G0 执行）

1. 以当前 `origin/main`（`785ff31`）为唯一主干基线。
2. 成员 A（`@CharOvO`）在 `docs/remediation-plan` 分支完成 G0 文档清理，先提交并推送同一 G0 提交到远端；B/C 评审签字前不得在该分支继续代码整改。
3. G0 文档推送后，从该文档提交创建独立整改代码分支 `feature/remediation-v12`；G1-G8 的代码、测试和阶段回填在该分支完成，不在 `docs/remediation-plan` 上混入代码。
4. 成员 C 将 `origin/feature/dev-08-query-dto` 与 `origin/feature/dev-09-period-buckets` 的有效实现合并到新的契约升级分支（`feature/g2-query-statistics-v12`），按本文第 5.1–5.2 章重构并保留可复用单测；旧 `dev-08`/`dev-09`/`dev-10` 分支在重构合入 `main` 后归档关闭。

### 8.2 阶段排期与依赖

| 阶段 | 目标 | 主责 | 前置 | 出口条件 |
|---|---|---|---|---|
| **G0 基线冻结** | 三人签字确认本文契约，清理旧文档口径，确定分支基线 | A 牵头，B+C 评审 | 无 | 只有一套设计/接口基线，三人完成 §11 签字 |
| **G1 契约与底座落码** | 落盘第 5 章全部接口/DTO/错误码、`pom.xml` 引入 FlatLaf、`BackgroundTaskExecutor`、`UiPreferencesStore`、`MetadataUsageService` 频次与明细补齐，以及 C 的服务 Stub；打标签 `g1-contracts-frozen` | A+C（B 评审） | G0 | 契约与 Stub 编译通过，单测全绿，B 可无阻塞启动 G3 |
| **G2 查询统计与图表组件** | 升级实现 `QueryService`、`StatisticsService`（含 `EntryOverviewView`）及 `OverviewBarChartPanel` / `AnnualHeatmapPanel` | C | G1 | 多选与双选规范化、三口径聚合、裁剪不变式、净收支热力图、5 种排序与命中测试全通过 |
| **G3 全局壳层与通用组件** | FlatLaf 主题与 Windows 顶部栏、可折叠侧栏、SVG 图标、微动效、AI 占位、分类选择器、标签输入器、单日期/双日历/时间滚轮、管理与清理弹层、`ErrorMessageMapper` | B | G1 | `1280×800` 与 `1440×900`（含高分屏缩放）无横向溢出，通用组件通过人工验收 |
| **G4 记一笔整改** | 双栏布局、标题区固定文案 AI 占位、右侧栏接入 `EntryOverviewView`、原位展开与草稿闭环 | B | G2, G3 | 新增/草稿/离开确认/右栏刷新闭环通过 |
| **G5 账单详细整改** | 外层范围、集成 C 双图表、唯一类型状态、筛选排序、日期分组、导航轨、居中编辑弹层、删除确认、双向返回上下文与 `requestId` 防乱序、`UiPreferencesStore` 偏好记忆 | B+C | G2, G3 | 三区域同口径联动（顶部摘要不塌缩），UI 无第二套过滤/聚合代码 |
| **G6 导入闭环** | 按 `C（解析/预览/汇总）-> A（原子提交审查）-> B（四阶段 UI）` 顺序推进，完成行内重校验、冲突批处理、结果页与批次最新日跳转 | C -> A -> B | G1, G2, G5 | 失败零部分写入，过期预览返回 `IMPORT_PREVIEW_STALE`，计数等式与批次跳转通过 |
| **G7 生命周期（DEV-15）** | `InstanceLock`、`StartupRecoveryService`、恢复诊断界面与受控退出（经 `BackgroundTaskExecutor` 等待写入完成） | A+B | G1, G5 | 锁竞争、备份恢复、双损坏保护、受控退出全部验收通过 |
| **G8 全量验收（DEV-16）** | 全量自动测试、全页双尺寸 GUI 验收、过期文案清零、打包（含 FlatLaf JAR）与另一台 JDK 21 Windows 机器演示 | 全员 | G1–G7 | `.\mvnw.cmd clean verify` 通过，新机器演示与文档核对通过 |

```text
G0 -> G1 (tag: g1-contracts-frozen)
G1 -> G2 (C) & G3 (B) 并行
G2 + G3 -> G4 (B) & G5 (B+C)
G1 + G2 + G5 -> G6 (C -> A -> B)
G1 + G5 -> G7 (A+B)
G1..G7 -> G8 (全员)
```

## 9. 测试与验证标准

### 9.1 自动测试必测项

- **查询与排序**：同维度 OR / 不同维度 AND / 空集合不限制；**`types = {INCOME, EXPENSE}` 自动规范化为空集**；类型、分类、标签、关键词、导入批次组合；`listImportBatches` 排序；5 种 `BillSortKey` 稳定排序与平手回退规则。
- **统计与三口径聚合**：`outerSummary` 与 `buckets` 不随单选收/支归零；`calendarDays` 与 `list` 严格受完整 `query` 约束；`DAY/WEEK/MONTH/YEAR` 自动粒度与边界裁剪新不变式（范围外剔除、首尾取交集、范围内零值保留）；闰年、跨年周、分母为 0；热力图 TOTAL 净支出/净收入/持平/无记录分类与最大值分母。
- **记一笔右侧栏与频次**：`EntryOverviewView` 当月汇总、12 月支出数组（无记录月为 `0L`）与最近 4 条排序；`allCategoryUsageCounts` 频次排序与中文 Collator 稳定性；`CategoryUsage` 包含受影响账单列表。
- **业务与事务**：`submissionId` 幂等、内容冲突、重启后幂等；`baseRevision` 过期返回 `STALE_SNAPSHOT`；分类删除迁移、标签删除清理、默认分类保护、P1-1 停用分类清理校验；通知失败不将已提交误报为失败。
- **导入**：CSV 引号逗号与字段换行、UTF-8 BOM 与 GBK 编码、微信/支付宝前置说明行与“不计收支”行、非法 `.xlsx` 拒绝（`UNSUPPORTED_FILE_TYPE`）；行内编辑（含修改 `type`）重校验；`ImportSessionSummary` 与 `commit()` 门禁一致；库内与文件内 `dedupKey` 重复；零条导入拒绝、`IMPORT_PREVIEW_STALE`、保存失败零部分写入；计数等式与 `retainedDuplicateCount`/`duplicateSkippedCount`/`latestOccurredDate`。
- **偏好与生命周期**：`ui-preferences.json` 完整保存/恢复多选分类与视图偏好、损坏回退默认值且不阻塞启动、不改账本 `revision`；`BackgroundTaskExecutor` 受控退出等待写入完成；单实例锁竞态、备份恢复归档原件、不覆盖旧文件；草稿与账单跨文件崩溃间隙。

### 9.2 GUI 人工验收必测项

- `1280×800` 与 `1440×900`（及 Windows `125%` / `150%` 缩放）三主页面 + 管理/清理/编辑弹层截图对照。
- FlatLaf Windows 自定义顶部栏拖动/双击最大化/贴边吸附正常；SVG 图标清晰不发虚；左侧栏折叠/展开动画平滑且状态不变；折叠态 AI 悬停展开面板与键盘可达；全应用焦点环与 Esc 逐层关闭。
- 记一笔新增、固定文案 AI 占位、切收支顶部 3 秒轻提示、分类/标签搜索高亮与内联创建、同名停用项拦截、IME 输入、时间清除显示“仅日期”、最近账单原位展开与双向返回上下文恢复。
- 账单详细全新启动默认 `TOTAL`、双日历反向清空与显式应用、外层端点禁用箭头、顶部“收支结余”不受收支单选归零、柱图零值灰色小凸起、柱图/热力图/筛选三方唯一类型同步、单日占比高亮、日期导航轨与定位、金额排序切普通列表、居中编辑弹层（含 `STALE_SNAPSHOT` 与保存后不符合筛选提示）、删除账单与空日期组移除、切页/重启后恢复多选分类。
- 导入选文件隐藏拖入区、自动识别与必填项人工确认、AI 不可用自动回退、冲突批处理、行内修复收支类型、提交失败保留预览、结果页跳转查看导入批次并自动定位最新发生日。
- 失效引用横幅关闭与重启再提示、专用清理页单笔与批量清理；锁冲突提示、损坏备份恢复弹窗与受控退出等待写入。

### 9.3 构建与交付验收

- `.\mvnw.cmd clean verify` 全部通过（0 失败、0 错误）。
- 打包产物主 JAR 与 `target/lib/` 完整（确认包含 `flatlaf` 与 `flatlaf-extras` JAR）；`--help`（退出 0）和非法 `--data-dir`（退出 2）行为符合说明。
- 新数据目录首次启动、重启加载、备份恢复与锁冲突均有实测记录。
- 复制到另一台 JDK 21 Windows 机器完成完整演示。

## 10. 变更与关闭规则

- 任一阶段或任务只有同时满足：**正常流程可用 + 错误反馈完整 + 重启持久化正确 + 针对性自动测试 + 文档/接口同步 + 非作者评审通过**，方可关闭。
- 纯视觉调整可不新增自动测试，但必须附 `1280×800` 与 `1440×900` 双尺寸 GUI 证据。
- 每次阶段出口必须同步更新 [development.md](development.md) 第 13.5 / 17 节与 [starflow-ui-spec.md](https://www.google.com/search?q=design/starflow-ui-spec.md) 第 17 节实施状态，禁止用设计稿或原型截图冒充 Java 已实现证据。

## 11. G0 三方签字确认

| 角色 | 账号 | 确认范围 | 签字状态 | 日期 |
|---|---|---|---|---|
| 成员 A（数据与业务） | `@CharOvO` | §5.3、§5.5.2、§5.5.3、§5.7、§5.8、§5.9 与存储/原子提交约束 | 待签字 | `YYYY-MM-DD` |
| 成员 B（主界面与交互） | `@qwxy319` | FlatLaf 接入、§5.4、§5.5、§6 全页面与交互验收标准 | 待签字 | `YYYY-MM-DD` |
| 成员 C（统计、图表与导入） | `@rogel-stone` | §5.1、§5.2、§5.4、§5.6 与裁剪/去重/汇总契约 | 待签字 | `YYYY-MM-DD` |
