# 星记 StarFlow 全方面整改方案与冻结接口标准

> 状态：整改执行标准（待三人签字进入 G0/G1，不代表代码已实施）
>
> 适用基线：`origin/main@785ff31`（含 `docs/starflow-ui-spec@7112352` 文档、v1.2 UI 规格与 Web 高保真原型）
>
> 更新：2026-12-01
>
> 本次修订：补齐元数据目录、导入批次、SettingsService、单实例锁/恢复动作、错误码 UI 行为、C 审计四项语义及统一装配/写入边界；原有冻结决策不变。
>
> 范围：成员 A（数据、业务、存储、装配与锁）、成员 B（Swing 主界面、交互、通用组件与页面状态）、成员 C（查询、统计、图表自绘组件与导入算法），以及三人共同承担的联动、生命周期与交付验收。

---

## 1. 文档目的与约束边界

本方案用于把当前项目从“DEV-07 完成的业务、存储与页面骨架”推进到“与最新 Web 原型和 UI 规格 v1.2 一致的完整桌面应用”，并作为 **A / B / C 三位成员并行整改的唯一接口与行为标准**。

本文解决：

- 统一文档、Web 原型、Java Swing 实现和 `dev-08` / `dev-09` / `dev-10` 分支之间的口径。
- 给出**可直接落码的 Java 接口、DTO、枚举、聚合口径、状态机与回调契约**，避免三人各自发明临时类型。
- 对审计发现的全部 P0 / P1 问题给出**已拍板的固定决策**，不留开放式“二选一”。
- 明确 A、B、C 的包级职责边界、分支整合路径、交叉评审点、自动测试与 GUI 验收清单。

本文不解决：

- 不替代 [开发文档](development.md)、[决策记录](decisions.md) 和 [UI 与交互设计规格](design/starflow-ui-spec.md) 的正式约束；发生变更时必须同步更新对应文档与代码。
- 不把 Web 原型变成 Java 运行时依赖。
- 不承诺真实 AI 模型接入、Excel（`.xls`/`.xlsx`）解析、第三方 Swing 主题库或跨会话交易号去重等未确认能力。

---

## 2. 整改基线与当前事实

### 2.1 当前仓库与分支事实

截至 2026-12-01：

- `origin/main`（`785ff31`）已合并 PR #17，包含 v1.2 UI 规格、Web 高保真原型（`docs/design/frontend-prototype/`）和 EXT-UI-01 阶段定义。
- DEV-01 至 DEV-07 已完成并合入主线，其中 DEV-07 覆盖账单/元数据服务、严格 JSON 仓储、提交协调器、独立草稿生命周期、EDT 数据变更分发及最小启动接线。
- 当前主线 Swing 尚不是 v1.2 最终页面：编辑账单仍跳转到记一笔表单，导入页为占位，账单详细缺少外层范围、双图表、多选筛选、5 种排序、日期分组和页面级日期导航轨，分类/标签管理为独立二级页。
- 远端特性分支现状：
  - `origin/feature/dev-08-query-dto`（`a81c78f`）：已实现旧版单值 `BillQuery`、`BillView`、`QueryService`、`DefaultQueryService`、`DateRange`。
  - `origin/feature/dev-09-period-buckets`（`6fdee8d`）：基于 DEV-08 实现了旧版 `PeriodBuckets`、`BucketTotal`、`DailyTotal`、`DayHighlight`、`AmountShare`、`StatisticsService`、`StatisticsContext`、`SelectionState`、`StatisticsView`。
  - `origin/feature/dev-10-chart-components`（`6fdee8d`）：当前与 `dev-09` 指向同一提交，尚未提交 Swing 图表组件实现。
  - 上述三个分支尚未合并最新 `origin/main` 的原型与 v1.2 规格，且其查询/统计 DTO 仍按旧版单值筛选与无外层范围设计，需按本文第 5 章升级重构。
- 需在 G0 同步清理的旧文档口径：[development.md](development.md)（首部状态及第 3、7.5、8.5 节中“网页原型待提供”“顶栏固定 AI 输入带”“热力图 TOTAL=收+支”）、[decisions.md](decisions.md)（“网页原型待提供”）、[collaboration.md](collaboration.md)（任务跟踪表旧状态）。
- 当前工作区执行 `.\mvnw.cmd test`：227 个测试，224 通过、3 个 Swing 窗口测试因 headless 跳过、0 失败、0 错误。

### 2.2 唯一设计与实现口径

整改期间必须遵守：

1. 视觉、布局、键盘和交互细节以 [UI 与交互设计规格](design/starflow-ui-spec.md) 和 [Web 原型](design/frontend-prototype/README.md) 为准。
2. 业务行为、模型字段、命令、错误码和提交事务以 [开发文档](development.md)、[决策记录](decisions.md) 与本文第 5 章冻结契约为准。
3. Web 原型中的 `cat-dining`、`tag-campus`、`bill-*`、`BATCH-*` 是虚构展示标识；Java 领域模型继续严格使用标准 `UUID`。
4. Web 原型不读写 `data.json` / `draft.json`，不是 Java 后端，也不得作为正式页面实现证据。
5. 若规格、原型和本文契约发生冲突，先通过评审修订文档，不得在单个页面静默采用另一套规则。

### 2.3 不预置完成状态

本方案中的“新增”“改造”“补齐”均为计划动作。除非代码、自动测试、GUI 验收（如适用）与双人评审全部通过，否则不得标记为已完成。

---

## 3. 目标与成功标准

整改完成后必须同时满足：

- `1280×800` 与 `1440×900` 窗口下正常使用，无页面级横向溢出。
- 全局壳层、Windows 风格顶部栏、可折叠左侧三项导航、AI 占位和视觉 token 与 v1.2 一致。
- 记一笔具备标题区 AI 占位、内容区双栏（中央表单独立滚动 + 右侧上下文栏 sticky）、标签式分类选择器、多选标签输入器、单日期日历与时间轮盘。
- 账单详细由同一份 `AppSnapshot` 和 `StatisticsService` 产出驱动外层摘要、双图表、公共筛选、5 种排序、日期分组列表和页面级日期导航轨，**UI 不存在第二套过滤/聚合算法**。
- 编辑账单使用账单详细页居中弹层（不使用草稿）；删除账单提供影响摘要确认，删除当组最后一笔立即移除空日期组。
- 分类/标签管理统一采用居中管理弹层，失效引用清理保留专用批量清理弹层（单笔 + 最多 500 笔原子提交）。
- 导入使用四阶段流程，自动识别列与人工确认失败项，支持单一勾选模型、行内修正与冲突批量决策，原子提交且保存失败无部分写入。
- 所有业务写入经应用服务与 `CommitCoordinator`；UI 偏好独立存于 `ui-preferences.json`，不污染账本 `revision`。
- DEV-15 单实例锁、启动恢复矩阵界面与受控退出通过完整验收。

---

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
| P0-1 | DEV-08 `BillQuery` 为单值类型/分类，与 v1.2 多选筛选冲突 | 按 §5.1 升级为多选 `Set<BillType>` / `Set<UUID>`（C 实现，A 评审） |
| P0-2 | `BillsView` 仍在 UI 内全量遍历账单，且记一笔右侧栏缺少汇总接口 | 按 §5.1–§5.2 由 C 提供统一 `QueryService` / `StatisticsService` 与 `EntryOverviewView`，B 删除 UI 本地计算 |
| P0-3 | DEV-09 `StatisticsContext`/`StatisticsView` 缺少外层范围、自动粒度 `DAY`、净收支热力图及 5 种排序，且保留旧 `temporaryType` | 按 §5.2 统一升级 `ChartGranularity`、`SelectionState`、`StatisticsContext`、`StatisticsView`（C 实现，A+B 评审） |
| P0-4 | 导入页为占位，缺少四阶段预览、行内重校验、批量决策与原子提交服务 | 按 §5.6 冻结 `ImportService` 与完整 DTO（C 核心算法，A 原子提交审查，B 四阶段 UI） |
| P0-5 | 原型中“外层摘要与柱状图不受 `query.types` 塌缩”与“热力图/列表受 `query.types` 过滤”未在接口层写死 | 按 §5.2.3 固定三口径聚合公式表，严禁实现层自行猜测 |

### 4.3 原 P1 待确认项（现已全部拍板固定）

| 编号 | 原问题 | 固定决策（所有成员按此执行） |
|---|---|---|
| P1-1 | 清理页允许空替代分类，但原分类停用时服务会拒绝 | **方案固定**：若选中账单的原分类已停用，`ReferenceCleanupView` 必须要求用户选择启用且兼容的替代分类（否则禁用提交并提示）；若原分类仍启用、仅标签停用，则允许保留原分类仅清理停用标签。`DefaultBillService.updateReferences` 校验规则保持不变。 |
| P1-2 | Web 的 `retainedDuplicateCount` / `duplicateSkippedCount` 不在 `ImportBatch` 中 | **方案固定**：不修改持久化实体 `ImportBatch`（保持 `schemaVersion = 1`），这两个字段放在 `ImportResult` DTO 中返回给结果页展示。 |
| P1-3 | Web 的 `localStorage` UI 偏好与 `data.json.settings` 边界不清 | **方案固定**：`sidebarCollapsed`、`importAiEnabled` 存入独立 `ui-preferences.json`（§5.7），不参与账本 `revision`；`data.json.settings` 保持结构不变，继续存默认分类与账单页退出/切换时的视图偏好。 |
| P1-4 | Swing 过期“尚未接入/等待 QueryService”文案 | **方案固定**：随对应阶段（G4/G5/G6）全部替换为正式状态或规范空态文案，G8 验收做全仓扫描清零。 |
| P1-5 | `BillQuery` 布尔组合规则未写入代码 | **方案固定**：同维度 OR（`types` / `categoryIds` / `tagIds`），不同维度 AND，空集合表示不限制；写入接口 Javadoc 与单元测试。 |
| P1-6 | 分类/标签管理采用二级页还是居中弹层 | **方案固定**：对齐 v1.2 Web 原型，从记一笔页与顶部失效引用横幅统一打开**居中管理弹层（`MetadataManagerDialog`）**，不再切走主页面（关闭后立即协调记一笔表单中已失效的分类/标签并轻提示）；同时保留专用**失效引用清理弹层（`ReferenceCleanupView`）**承载单笔与最多 500 笔批量清理。 |
| P1-7 | 单日范围 `DAY` 粒度与现有 `ViewMode` 枚举冲突 | **方案固定**：保留 `domain.enums.ViewMode`（`YEAR / MONTH / WEEK`）不变以保证 `Settings` JSON 兼容；在 `domain.statistics` 新增 `ChartGranularity`（`YEAR / MONTH / WEEK / DAY`），手动覆盖只接受 `ViewMode`，`DAY` 仅在 `outerRange.dayCount() == 1` 时自动生成。 |
| P1-8 | Swing 自绘图表组件（柱图、热力点阵）归属冲突 | **方案固定**：严格沿用 [collaboration.md](collaboration.md) 分工——**C 负责 `com.starflow.ui.component.statistics` 中的柱状图与全年热力点阵自绘组件及命中事件**；**B 负责 `BillsView` 布局集成、筛选栏、双日历、日期导航轨、编辑/删除弹层与页面状态**。接口见 §5.4。 |

### 4.4 明确不纳入本阶段交付（严禁误记为已完成）

- 真实 AI 大模型接入、API Key 设置或任何网络请求（记一笔 AI 输入与左侧 AI 建议为明确“未开放”占位；导入 AI 增强通过 `AiCategoryAdvisor` 端口默认返回不可用并自动回退普通导入）。
- Excel（`.xls` / `.xlsx`）解析（导入选文件阶段显式拦截并提示暂不支持）。
- 第三方 Swing 主题库替换（视觉 token 仍集中于 `ThemeManager` 封装标准 Swing/AWT）。
- 基于外部交易号的跨会话去重。
- 独立设置页专题（仅保留现有默认分类设置入口，最近账单条数固定默认 4 条）。

---

## 5. 冻结的共享契约与 Java 接口标准

> 本章所有包名、类名、枚举值和字段均为 **A / B / C 共同遵守的唯一契约**。任何修改必须先双人评审并同步更新本文与所有调用方。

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

    public static BillQuery none();
    public boolean isUnfiltered();

    /** 返回去掉 types 后的查询，供外层摘要与柱状图双柱使用，避免单选收/支后另一侧柱塌缩归零。 */
    public BillQuery withoutTypes();

    /**
     * 唯一类型派生关系（图表 2 收/支/总切换与公共筛选 types 共享此唯一来源）：
     * types 仅含 INCOME -> INCOME；仅含 EXPENSE -> EXPENSE；空或同时含两者 -> TOTAL。
     */
    public CalendarMetric derivedCalendarMetric();
}

public enum BillSortKey {
    OCCURRED_DESC, // occurredAt DESC -> createdAt DESC -> id ASC（默认）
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
        String categoryIconKey,   // 可空
        String categoryColorHex,
        boolean categoryEnabled,  // 用于列表标注“(停用)”
        List<UUID> tagIds,
        List<String> tagNames,    // 已按 DisplayNameOrder 排序
        PaymentMethod paymentMethod, // 可空
        String note,
        BillSource source,
        UUID importBatchId) {     // MANUAL 时为 null
}

public record DateGroupView(
        LocalDate date,
        List<BillView> bills,
        long expenseCent) {       // 当前 activeListRange + 完整 query 下该日 EXPENSE 合计，仅用于导航轨气泡；日期组标题不显示合计
}

public interface QueryService {
    List<BillView> query(AppSnapshot snapshot, BillQuery query, DateRange range, BillSortKey sortKey);
}
```

`DateRange` 全局固定为左闭右开：`[startInclusive, endExclusive)`。UI 双日历的起止日均为闭区间，转换时必须使用 `endExclusive = selectedEnd.plusDays(1)`；列表、分桶、日历和查询服务不得各自解释闭区间。

固定规则：

- `types`、`categoryIds`、`tagIds` 不可为 `null`、不可含 `null` 元素，构造时转为不可变 `Set.copyOf`；空集合表示不限制。
- 同一维度内取 **OR**，不同维度之间取 **AND**；`keyword` 忽略首尾空白与大小写，匹配 `merchantOrPurpose`、`note`、分类名和任意标签名。
- `BillView` 与 `ReferenceBillView` 均为只读展示 DTO，严禁作为修改入口；编辑必须按 `billId` 读取最新 `AppSnapshot` 并携带 `baseRevision`。

**C 审计待拍板的四类语义已固定如下（G0/G1 必须按此落码）：**

1. **`Settings.lastCalendarMetric` 与 `query.types` 映射**：热力图指标仍由 `query.types` 唯一派生，`lastCalendarMetric` 只用于首次打开账单页时的初始化。初始化映射固定为：
   - `EXPENSE` → `types = Set.of(EXPENSE)`
   - `INCOME` → `types = Set.of(INCOME)`
   - `TOTAL` → `types = Set.of()`（空集表示总）
   因而若希望首屏热力图为“支出”，公共筛选必须同步显示“支出已选”；原型初始 `types=[]` 仅作为原型演示值，不覆盖旧版 `Settings` 的初始 `EXPENSE`。初始化完成后 `lastCalendarMetric` 不再参与任何派生，离开页面时回写值必须由 `derivedCalendarMetric()` 生成，禁止另存第二份指标状态。

2. **`Settings.lastCategoryId` 单值 vs `BillQuery.categoryIds` 多选**：`Settings` 保持 `schemaVersion=1` 不扩张为列表，首屏最多恢复一个分类筛选。若离开时 `categoryIds` 为空，回存 `null`；仅一个值，回存该值；多个值，按 `DisplayNameOrder` 取排序后的第一个回存，并在页面重新打开时明确显示“仅恢复上次的第一个分类筛选”，不得静默丢弃其余筛选或假装已完整恢复。完整多选筛选属于运行期 `BillsPageState`，不进入 `Settings`。

3. **`types={INCOME,EXPENSE}` 规范化**：`BillQuery` 构造器必须把同时含 `INCOME` 与 `EXPENSE` 的集合规范化为空集 `Set.of()`，空集是“总/不限类型”的唯一表示。禁止把 `{INCOME,EXPENSE}` 作为持久化或运行期规范状态；柱图/热力图/公共筛选的“总”状态一律写空集。因而 `hasPublicFilter` 与“清除筛选”只检查规范化后的查询：`types={INCOME,EXPENSE}` 不得显示为有类型筛选。

4. **裁剪后柱桶覆盖口径**：`StatisticsView` 不再要求柱桶覆盖完整 `periodRange`，而要求 `buckets` 严格覆盖 `periodWindow.clippedRange`，即所有桶 `DateRange` 互不重叠且并集恰好等于裁剪范围；首尾桶允许是不完整自然周/自然月，但仍必须保留原 `bucket.key` 与原始周期标签。不得生成超出外层范围的桶，也不得因裁剪删除首尾桶。空桶必须保留，收入/支出均为 0，日占比为 0；只有外层范围内完全没有账单时仍保留完整柱桶结构。新校验不变式固定为：`sum(bucket.range.dayCount()) == clippedRange.dayCount()` 且桶按时间升序连续无缝隙。

---

### 5.2 统计、联动与记一笔右侧栏契约（`com.starflow.domain.statistics` & `com.starflow.application.statistics`）

由 C 实现（升级 DEV-09 分支），A/B 评审。

#### 5.2.1 领域值对象（`com.starflow.domain.statistics`）

```java
package com.starflow.domain.statistics;

public enum ChartGranularity {
    YEAR, MONTH, WEEK, DAY;

    /** 仅用于手动覆盖：ViewMode 不含 DAY。 */
    public static ChartGranularity from(ViewMode mode);
    /**
     * 规格 §10.5 自动粒度：
     * 1 天 -> DAY；2..31 天 -> WEEK；32..365 天 -> MONTH；>365 天 -> YEAR
     */
    public static ChartGranularity autoForSpanDays(long spanDays);

    /**
     * 唯一有效粒度解析：
     * singleDayForced=true 时恒为 DAY；否则 override 非空用 override，空则用 autoForSpanDays。
     */
    public static ChartGranularity resolve(ViewMode override, long spanDays, boolean singleDayForced);
}

public record AmountSummary(long incomeCent, long expenseCent, long balanceCent) {
    public static AmountSummary of(long incomeCent, long expenseCent); // Math.subtractExact
}

public record PeriodWindow(
        ChartGranularity mode,
        DateRange rawRange,
        DateRange clippedRange,      // 与 effectiveOuterRange 取交集
        String title,                // 如 "2026年11月"
        String navLabel,             // 如 "2026-11"、"2026"、"2026-11-24 ~ 11-30"
        boolean canStepPrev,         // rawRange.startInclusive().isAfter(outerStart)
        boolean canStepNext,         // rawRange.endExclusive().isBefore(outerEndExclusive)
        List<PeriodBucket> buckets) {
}
```

- 沿用 DEV-09 已实现的 `DateRange`（左闭右开）、`PeriodBucket`、`BucketTotal`、`DailyTotal`、`DayHighlight`、`AmountShare`、`StatisticsAmounts`。
- `PeriodBuckets` 新增 `windowWithinOuter(ChartGranularity mode, LocalDate anchorDate, DateRange effectiveOuter)`，保证所有桶与周期导航严格裁剪在 `effectiveOuter` 内，永不越界。

#### 5.2.2 选区、上下文与视图 DTO（`com.starflow.application.statistics`）

```java
package com.starflow.application.statistics;

/**
 * 账单详细页唯一图表选区。
 * 注意：v1.2 已废除旧版 Period.temporaryType；点击柱体直接修改 BillQuery.types，
 * 保证柱图、热力图收/支/总与公共筛选类型只有唯一状态来源。
 */
public sealed interface SelectionState {
    record None() implements SelectionState {}
    record Bar(String bucketKey, DateRange range) implements SelectionState {}
    record Day(LocalDate date) implements SelectionState {}
}

public record StatisticsContext(
        DateRange outerRange,          // 可空；null 表示全账本范围（最早账单日 ~ 今天）
        ViewMode granularityOverride,  // 可空；null 表示按外层跨度自动粒度
        LocalDate anchorDate,          // 必填；服务内部自动裁剪到 effectiveOuterRange
        BillQuery query,               // 必填；无筛选传 BillQuery.none()
        SelectionState selection,      // 可空；null 视为 None
        BillSortKey sortKey) {         // 可空；null 视为 OCCURRED_DESC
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
        boolean hasPublicFilter,
        boolean hasAnyActiveFilter) {
}

/** 记一笔右侧上下文栏一次性只读视图（禁止 B 在 UI 遍历全量账单自行汇总）。 */
public record EntryOverviewView(
        long snapshotRevision,
        int year,
        int month,
        AmountSummary currentMonthSummary,    // 当月（today 所在自然月）总收入/总支出/结余
        List<Long> monthlyExpenseCents12,     // 当年 1..12 月每月支出分值（长度恒为 12）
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
| `outerSummary`（顶部摘要） | `query.withoutTypes()` | `effectiveOuterRange` | 顶部摘要固定按外层范围统计，不因点击单柱或切热力图收/支而把另一侧归零 |
| `buckets`（图表 1 双柱） | `query.withoutTypes()` | `periodWindow.clippedRange` | 保留收/支双柱高度（非选中侧淡化至低透明度），确保用户随时可点击另一侧柱切换筛选 |
| `calendarDays`（图表 2 热力点阵） | 完整 `query` | `effectiveOuterRange` ∩ `anchorYear` | 严格在外层范围与公共筛选内统计；外层范围外与未来日置灰禁用 |
| `list` / `dateGroups` / `subRangeSummary` | 完整 `query` | `activeListRange`（无选区=`periodWindow.clippedRange`，选柱=`Bar.range`，选日=`[date, date+1)`） | 列表与“当前选中范围合计”口径 100% 一致 |
| `dayHighlight`（日占比） | 完整 `query` 分子 / `buckets` 对应桶同类型分母 | `Day.date` 所属桶 | 收入/支出分别计算，分母为 0 返回 0.0 |

#### 5.2.4 热力点阵着色规则（v1.2 固定标准）

- **INCOME 模式**：按 `day.incomeCent / calendarMaxMetricCent` 四档绿阶（`#CBEBD9`、`#8ED4AE`、`#4FB57F`、`#248A5B`）；0 值为 `#EAECEF`。图例：`收入低 → 收入高`。
- **EXPENSE 模式**：按 `day.expenseCent / calendarMaxMetricCent` 四档红阶（`#FAD9D6`、`#F0ACA5`、`#E27E74`、`#D15B52`）；0 值为 `#EAECEF`。图例：`支出低 → 支出高`。
- **TOTAL 模式（净收支双色阶，取代旧文档 `income+expense` 强度）**：
  - `incomeCent == 0 && expenseCent == 0`：无记录 `#EAECEF`。
  - `net = incomeCent - expenseCent > 0`：按 `net / maxDailyNetIncomeCent` 四档绿阶。
  - `net < 0`：按 `(-net) / maxDailyNetExpenseCent` 四档红阶。
  - `net == 0 && incomeCent > 0`（收支持平且有发生额）：固定石板蓝 `#7F8EA8`，独立于无记录色。
  - 图例：`无记录`、`净支出`（红 4 档）、`持平`（蓝）、`净收入`（绿 4 档）。
- 外层范围外与晚于 `today` 的日期：不可点击、低透明度弱化（`#F4F4F6`）。

---

### 5.3 元数据目录与批量频次契约（`com.starflow.application.metadata`）

由 A 在现有 `MetadataUsageService` 基础上补齐，供 B 的分类/标签选择器、管理弹层和失效引用横幅使用。页面不得同时从 `AppSnapshot.data().categories()/tags()` 读取目录、再从另一个服务读取使用次数，否则同一界面会出现跨 revision 的双源。

```java
public record CategoryCatalogItem(
        UUID categoryId,
        String name,
        CategoryScope scope,
        String iconKey,              // 可空
        String colorHex,
        boolean enabled,
        boolean builtIn,
        boolean defaultIncome,
        boolean defaultExpense,
        int usageCount) {
}

public record TagCatalogItem(
        UUID tagId,
        String name,
        String colorHex,
        boolean enabled,
        int usageCount) {
}

/** 同一快照 revision 下的完整选择器/管理弹层目录，列表不可变。 */
public record MetadataCatalogView(
        long snapshotRevision,
        List<CategoryCatalogItem> categories,
        List<TagCatalogItem> tags,
        UUID defaultIncomeCategoryId,
        UUID defaultExpenseCategoryId) {
}

public interface MetadataUsageService {
    MetadataCatalogView catalog();
    CategoryUsage categoryUsage(UUID categoryId);
    TagUsage tagUsage(UUID tagId);
    DisabledReferenceReport disabledReferenceReport();

    /** 兼容独立频次查询；不替代 catalog() 的单 revision 目录快照。 */
    Map<UUID, Integer> allCategoryUsageCounts();
    Map<UUID, Integer> allTagUsageCounts();
}
```

固定规则：

- `catalog()` 的目录、默认分类和 usageCount 必须来自同一个已提交快照，并返回该快照 revision。
- 分类与标签均包含启用/停用项；选择器只允许新选启用且兼容项，编辑旧账单时可展示原停用项。
- 名称排序统一使用 `DisplayNameOrder`；选择器使用次数降序时，同频次仍以 `DisplayNameOrder` 稳定排序。
- `categoryUsage()` / `tagUsage()` 继续返回受影响账单明细，供删除确认展开列表；`disabledReferenceReport()` 继续供全局横幅和清理弹层。
- 不把 usageCount 写回持久化实体，也不在 UI 中遍历全部账单计算。

---

### 5.4 图表组件交互契约（`com.starflow.ui.component.statistics`）

由 C 实现两个纯 Swing 自绘组件，B 在 `BillsView` 中装配并统一维护 `BillsPageState`：

```java
package com.starflow.ui.component.statistics;

public interface OverviewBarChartListener {
    void onBarClicked(PeriodBucket bucket, BillType barType);
    void onGranularitySelected(ViewMode mode);
    void onAutoGranularityRequested();
    void onStepPeriod(int delta); // -1 上一周期，+1 下一周期
    void onClearSelectionRequested();
}

public interface AnnualHeatmapListener {
    void onDayClicked(LocalDate date);
    void onMetricSelected(CalendarMetric metric);
}
```

- 组件只提供 `render(StatisticsView view, SelectionState selection)` 接收数据并重绘，不持有 `AppSnapshot`，不自行修改筛选或发起后台线程。
- 点击联动状态变更规则（由 B 的 `BillsView` 控制器统一执行）：
  - **点柱体 `(bucket, barType)`**：若当前已是同一 `bucket.key` 且 `query.types` 仅含 `barType`，则清除选区（`SelectionState.None`）并将 `query.types` 恢复为空集合（“总”）；否则设为 `SelectionState.Bar(bucket.key, bucket.range)` 并将 `query.types` 设为 `Set.of(barType)`。
  - **点热力图某日 `date`**：若当前已是 `SelectionState.Day(date)`，则清除选区；否则 `anchorDate = date` 且 `selection = SelectionState.Day(date)`（保留当前 `query.types`）。
  - **切换热力图 `metric`**：`INCOME -> Set.of(INCOME)`，`EXPENSE -> Set.of(EXPENSE)`，`TOTAL -> Set.of()`。

---

### 5.5 页面状态、双向返回上下文与异步防乱序契约（`com.starflow.ui`）

由 B 实现，A/C 评审：

```java
package com.starflow.ui.bills;

public record BillsPageState(
        DateRange outerRange,          // 可空
        ViewMode granularityOverride,  // 可空
        LocalDate anchorDate,          // 必填
        BillQuery query,               // 必填
        BillSortKey sortKey,           // 必填
        SelectionState selection,      // 必填
        int scrollPosition,
        UUID selectedBillId) {         // 可空
}
```

```java
package com.starflow.ui.navigation;

public record NavigationReturnContext(
        PageId sourcePage,
        int scrollPosition,
        UUID expandedRecentBillId,     // 从记一笔最近账单跳转时非空
        BillsPageState billsPageState, // 从账单页跳转时非空
        String focusTargetId) {        // 可空
}
```

- **双向返回上下文**：
  - 记一笔右栏点击“查看详情”或“编辑账单” → 保存 `NavigationReturnContext(PageId.ENTRY, entryScrollTop, billId, null, ...)` → 切到 `BILLS`（若目标账单在当前 `outerRange` 外则自动重置 `outerRange = null` 并定位 `anchorDate = billDate`），高亮目标行 2 秒；若为编辑则同时打开居中编辑弹层；顶部显示返回上下文提示条“← 返回记一笔并恢复展开”，返回后恢复记一笔滚动位置与原位展开面板并刷新内容。
  - 账单详细页直接编辑账单 → 居中弹层保存，不切页，保持当前滚动位置；保存后若不再符合当前筛选，顶部显示黄色提示条“账单已保存，但不符合当前筛选”，提供“查看该账单 / 清除筛选 / 关闭”。
- **异步查询防乱序**：`BillsView` 每次触发后台 `StatisticsService.calculate` 时递增 `long requestId`；回到 EDT 时仅当 `requestId == latestRequestId && view.snapshotRevision() == currentSnapshot.revision()` 才渲染，丢弃过期结果。
- `selectedBillId` 仅用于定位/高亮，2 秒后清空；不得作为业务查询条件。
- `scrollPosition` 指账单详细整页滚动位置，不是表格或日期组内部滚动。
- 金额排序 `flatMode=true` 时 `dateGroups=[]` 且不渲染日期导航轨。
- 外层范围清空时 `effectiveOuterRange = [最早账单日, today]`；空账本固定 `[today, today+1)`，锚点裁剪后回写页面状态。

**页面壳与业务状态分离**：现有 `UiState(EMPTY/READY/BUSY/ERROR)` 只表示页面最小加载状态，不得代替以下状态机：

- 导入：`CHOOSE_FILE / CONFIRM_MAPPING / PREVIEW / COMMITTING / RESULT / FAILED`，提交期间禁止取消和重复提交。
- 草稿/新增：`UNSAVED / DRAFT_SAVED / BILL_COMMITTING / BILL_COMMITTED_CLEANUP_PENDING / SAVE_FAILED`。
- 恢复：`StartupDiagnosis` 的五个分支。
- 引用横幅：本次运行期 `VISIBLE / DISMISSED`，重启后重新依据快照判断。
- 页面跳转返回上下文：只保存会话内状态，不写入账本或偏好文件。


---

### 5.6 导入四阶段完整契约（`com.starflow.application.importing`）

由 C 实现解析/映射/校验/去重/预览，A 共同实现与评审原子提交，B 实现四阶段 UI。

```java
package com.starflow.application.importing;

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
        List<List<String>> sampleRows,       // 最多前 3 行脱敏样例
        ImportColumnMapping detectedMapping,
        Map<String, Boolean> autoRecognizedFlags) {
}

public enum ImportDecisionState {
    RESOLVED,  // 分类已确定（自动采用或用户已确认）
    CONFLICT,  // 文件原分类与 AI 候选冲突，需决策
    PENDING    // 无法自动确定分类，需指定分类
}

public record ImportRowDraft(
        String rowId,
        int rowNumber,                       // 1-based 原始业务行号
        List<String> rawCells,
        String dateText,
        String timeText,                     // 可空/空串表示 DATE 精度
        BillType type,                       // 无法识别时为 null
        String amountText,
        long parsedAmountCent,               // 无效时为 0
        String purpose,
        String note,
        PaymentMethod paymentMethod,         // 可空
        String fileCategoryName,
        UUID fileCategoryId,                 // 可空
        UUID aiCategoryId,                   // 可空
        UUID selectedCategoryId,             // 可空
        boolean userConfirmedCategory,
        ImportDecisionState decisionState,
        String decisionNote,
        boolean duplicate,
        String duplicateSource,              // "" / "与账本已有记录疑似重复" / "与本文件前序行疑似重复"
        boolean invalid,
        String invalidReason,
        boolean explicitlySkippedInvalid,
        boolean selected) {                  // 单一勾选模型
}

public record ImportSession(
        UUID sessionId,
        long baseRevision,
        ImportFileInfo fileInfo,
        ImportColumnMapping mapping,
        boolean aiRequested,
        boolean aiEffective,
        String aiFallbackReason,             // AI 不可用时非空
        List<ImportRowDraft> rows) {
}

public record ImportRowEditCommand(
        String rowId,
        String dateText,
        String amountText,
        String purpose,
        UUID selectedCategoryId,             // 可空（清空为 PENDING）
        Boolean selected) {                  // 可空表示不改勾选
}

public enum ImportBatchDecisionType {
    USE_FILE,
    USE_AI,
    ASSIGN_CATEGORY,
    USE_DEFAULT,
    SKIP_INVALID
}

public record ImportBatchDecisionCommand(
        ImportBatchDecisionType type,
        UUID targetCategoryId) {             // 仅 ASSIGN_CATEGORY 时必填
}

public record ImportCommitCommand(
        UUID sessionId,
        long baseRevision,
        ImportFileInfo fileInfo,
        List<ImportRowDraft> finalRows) {
}

public record ImportResult(
        ImportBatch batch,
        int retainedDuplicateCount,          // 疑似重复但被用户明确保留并写入的笔数
        int duplicateSkippedCount) {         // 疑似重复且被跳过的笔数
}

/** 账单页批次胶囊和结果页跳转使用；不得让 UI 直接遍历 ImportBatch 持久化实体。 */
public record ImportBatchView(
        UUID id,
        BillSource platform,
        String fileName,
        ImportFileType fileType,
        LocalDateTime importedAt,
        int totalRows,
        int acceptedRows,
        int duplicateRows,
        int invalidRows,
        int skippedRows,
        ImportStatus status) {
}

public interface ImportQueryService {
    List<ImportBatchView> recentBatches(int limit);
    Optional<ImportBatchView> find(UUID importBatchId);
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
    Result<ImportSession> updateRow(AppSnapshot snapshot, ImportSession session, ImportRowEditCommand edit);
    Result<ImportSession> applyBatchDecision(AppSnapshot snapshot, ImportSession session,
                                             ImportBatchDecisionCommand decision);
    Result<CommandSuccess<ImportResult>> commit(ImportCommitCommand command);
}
```

导入文件支持矩阵：

| 扩展名 | `ImportFileType` | V1.0 行为 |
|---|---|---|
| `.csv` | `CSV` | 允许；仅 UTF-8 CSV，必须覆盖 BOM、引号逗号与引号内换行 |
| `.xls` | `XLS` | 可被枚举识别，但解析器未实现时返回 `UNSUPPORTED_FORMAT` |
| `.xlsx` | `XLSX` | 同上；不得仅因扩展名放行 |
| 其他 | 不进入业务枚举 | 文件选择阶段明确拒绝 |

- 扩展名与实际内容不一致时，以真实内容/适配器识别结果为准；不得只凭文件名判断平台或格式。
- 空表头、零业务行属于文件级错误，不进入逐行预览。
- 预览可包含逐行无效项；零条可导入行在提交时返回 `VALIDATION_ERROR`，提示“没有可导入记录”。

行状态与勾选优先级固定为：

1. `INVALID`：优先于重复、冲突和待决策；默认不选中，勾选后禁止提交，除非用户改为跳过。
2. `CONFLICT` / `PENDING`：默认选中并显示“待处理”；提交前必须全部解决。
3. `DUPLICATE`：仅在有效行上判定；默认不选中，用户明确勾选后计入“用户保留重复”。
4. `READY`：默认选中。

计数定义：

- `acceptedRows = !invalid && selected`
- `skippedRows = !invalid && !selected`
- `invalidRows = invalid`（不论是否被标记跳过）
- `retainedDuplicateCount = valid && selected && duplicate`
- `duplicateSkippedCount = valid && !selected && duplicate`
- `duplicateRows = retainedDuplicateCount + duplicateSkippedCount`
- 必须满足 `totalRows = acceptedRows + skippedRows + invalidRows`，且 `duplicateRows <= acceptedRows + skippedRows`。

去重指纹固定使用无歧义、长度前缀或转义后的 UTF-8 结构化字节计算 SHA-256 小写 64 位十六进制。首版字段固定为：`type`、账单日期 `yyyy-MM-dd`、`amountCent`、`purpose.strip()`（保留大小写）、可选时间 `HH:mm:ss`（无时间为空串）、`source platform`。不得使用简单不可转义分隔符拼接。编辑账单内容后必须重算 `dedupKey`；文件内重复比较包含前序合法行。支付方式不参与指纹，且文件未识别支付方式时保持 `null`，不得按平台自动兜底。

导入提交固定约束：

- 提交前校验：无未解决的 `CONFLICT`/`PENDING` 行、无已勾选的 `invalid` 行、选中有效行 `acceptedRows > 0`（否则返回 `VALIDATION_ERROR` 提示“没有可导入记录”）。
- `baseRevision` 校验：若账本快照已变化，重新执行重复与引用校验；若结果变化返回 `ErrorCode.IMPORT_PREVIEW_STALE`，不得静默改勾选。
- 原子提交：所有选中有效行各生成新 `UUID` 与唯一 `submissionId = UUID.randomUUID()`、结构化内容指纹 `dedupKey`（SHA-256 小写 64 位），连同新建 `ImportBatch` 在单次 `CommitCoordinator` 事务内写入；只保存一次，`revision + 1`。
- 计数等式严格满足 `totalRows = acceptedRows + skippedRows + invalidRows`，`duplicateRows = retainedDuplicateCount + duplicateSkippedCount <= acceptedRows + skippedRows`。

---

### 5.7 `Settings` 与 `ui-preferences.json` 边界契约

由 A 实现路径与存储端口，B 接入窗口和导入开关：

- [AppPaths.java](../src/main/java/com/starflow/bootstrap/AppPaths.java) 新增 `public Path uiPreferencesFile()` → `<data-dir>/ui-preferences.json`。
- 新增 `com.starflow.application.preferences`：

```java
public record UiPreferences(
        boolean sidebarCollapsed,
        boolean importAiEnabled) {
    public static UiPreferences defaults() {
        return new UiPreferences(false, false);
    }
}

public interface UiPreferencesStore {
    UiPreferences load();            // 不存在或损坏时回退 defaults()，不阻塞启动
    Result<Void> save(UiPreferences preferences); // 同目录 tmp 原子替换，不改账本 revision
}
```

- `load()` 对不存在、权限不足、JSON 损坏和未知字段均只记录诊断并回退 `defaults()`，不得阻塞启动。
- `save()` 失败必须保留旧偏好；UI 可提示但不得把账本业务操作判为失败，也不得修改账本 `revision`。
- 偏好文件只保存 `sidebarCollapsed`、`importAiEnabled`；滚动位置、返回上下文等会话状态不写入该文件。

- `data.json.settings`（`Settings` 实体，`schemaVersion = 1`）保持兼容：
  - `defaultIncomeCategoryId` / `defaultExpenseCategoryId` 只通过 `MetadataService.setDefaultCategories` 修改。
  - `lastViewMode`、`lastSelectedDate`、`lastCalendarMetric`、`lastCategoryId`、`lastTagIds` 仅用于账单详细页首次初始化恢复，并通过 `SettingsService` 在**离开账单页或受控退出时**合并落盘，**不在每次点击图表时写盘**。

```java
package com.starflow.application.settings;

public record ViewPreferences(
        long baseRevision,
        ViewMode lastViewMode,
        LocalDate lastSelectedDate,
        CalendarMetric lastCalendarMetric,
        UUID lastCategoryId,          // 可空
        List<UUID> lastTagIds) {      // 不可为空，不可含 null/重复项
}

public interface SettingsService {
    Result<CommandSuccess<Settings>> updateViewPreferences(ViewPreferences preferences);
}
```

固定规则：

- `SettingsService` 只修改五项视图偏好，不修改默认分类。
- 页面离开/切换时提交；`baseRevision` 过期返回 `STALE_SNAPSHOT`，基于最新快照重放偏好合并，不覆盖同时发生的默认分类修改，也不自动覆盖新账单数据。
- 失效的 `lastCategoryId` / `lastTagIds` 在恢复时清空并提示；交易数据不因此删除。
- 保存失败保留页面当前筛选并提示，不得假装偏好已保存。

---

### 5.8 DEV-15 单实例锁与启动恢复契约（`com.starflow.bootstrap`）

由 A 主导锁与恢复编排，B 配合异常诊断弹窗：

- `InstanceLock`：基于 `<data-dir>/app.lock` 真实 `FileChannel.tryLock()`，先于一切可写数据访问获取；占用时返回 `ErrorCode.INSTANCE_LOCKED` 并展示明确路径原因，禁止第二个实例可写启动；受控退出等待所有写入完成后释放。锁文件存在本身不代表占用，必须以锁获取结果为准。

```java
public interface InstanceLock extends AutoCloseable {
    static InstanceLock acquire(Path lockFile) throws IOException;
    boolean isHeld();
    @Override void close();
}
```

- `StartupRecoveryService` 与诊断动作固定为：

```java
public sealed interface StartupDiagnosis {
    record Ready(AppContext context) implements StartupDiagnosis {}
    record BackupRecoverable(Path mainFile, Path backupFile, LocalDateTime backupSavedAt,
                             String reason) implements StartupDiagnosis {}
    record CorruptedUnrecoverable(String reason, Path dataDir) implements StartupDiagnosis {}
    record UnsupportedVersion(int foundVersion, int supportedVersion) implements StartupDiagnosis {}
    record InstanceLocked(Path lockFile) implements StartupDiagnosis {}
}

public interface StartupRecoveryService {
    StartupDiagnosis diagnose();
    Result<AppContext> recoverBackup();
    Result<AppContext> initializeNewLedger(boolean confirmed);
}
```

- 启动顺序固定为：解析 `AppPaths` → 获取 `InstanceLock` → 诊断主文件/备份/tmp/recovery → 构造 `AppContext` 或进入诊断界面。
- 诊断与用户确认期间必须保持锁；恢复成功前不得构造可写 `AppContext`，不得启动导入、元数据或账单写入服务。
- `recoverBackup()` 必须先校验备份，再把损坏主文件归档到 `recovery/` 且不覆盖已有归档，最后恢复备份并重新完成完整业务校验。
- 恢复失败必须保留 `main` / `backup` / `recovery` 现场并返回可重试诊断；不得回退为空账本。
- 仅诊断出可作为恢复依据时展示 `BackupRecoverable`；只有 tmp 或多个残留文件时展示 `CorruptedUnrecoverable`，不自动选择“最新”。
- `UnsupportedVersion` 只读拒绝可写加载，不得用旧备份覆盖高版本主文件。
- `initializeNewLedger(true)` 仅在用户明确选择“新建账本”后调用；未确认或双损坏时必须拒绝。
- 恢复界面严格遵守 [development.md §10.5](development.md#105-恢复矩阵)。

---

### 5.9 `AppContext` 装配扩充清单（`com.starflow.bootstrap`）

由 A 统一维护 [AppContext.java](../src/main/java/com/starflow/bootstrap/AppContext.java)，在现有字段基础上按阶段补齐：

- `MetadataUsageService` 已是现有字段，G1 扩展 `catalog()`（A）
- `EntryDraftService entryDraftService`（G1；替代 `App.main` 手工装配）
- `QueryService queryService`（G2，C）
- `ImportQueryService importQueryService`（G6，C/A）
- `StatisticsService statisticsService`（G2，C）
- `ImportService importService`（G6，C/A）
- `UiPreferencesStore uiPreferencesStore`（G3，A）
- `SettingsService settingsService`（G5，A）
- `InstanceLock instanceLock`（G7，A）

`AppContext` 构造完成的含义是：锁、快照、仓储、协调器、所有业务服务与草稿/偏好服务已经可用。B 的窗口不得继续依赖可空服务参数拼装生产装配；测试替身通过显式构造器或测试工厂注入。

---

## 6. 全页面与组件整改清单

### 6.1 全局壳层（主责 B）

- [ ] Windows 风格顶部栏（`— □ ×`、窗口拖动、双击最大化/还原），品牌星点与尾迹只出现在顶部栏。
- [ ] 左侧三项主导航（记一笔、账单详细、导入账单）和内部折叠/展开按钮，折叠态保留当前页/筛选/滚动位置/右栏状态，偏好持久化至 `ui-preferences.json`。
- [ ] 左侧底部“AI 建议 / 后续功能”占位：展开态点击弹说明框；折叠态悬停 150ms 向右滑出面板（离开 200ms 收起，支持键盘聚焦与点击固定）。
- [ ] 全局失效引用悬浮横幅（展示受影响账单数、停用分类/标签数，可本次运行期关闭，重启仍存在则再提示；点击可进管理或专用清理弹层）。
- [ ] 统一视觉 token（[starflow-ui-spec.md §3](design/starflow-ui-spec.md#3-视觉语言)）、焦点环（3px 品牌蓝）、顶部 3 秒轻提示（悬停暂停）、modal/popover 与 Esc 逐层关闭。
- [ ] `1280×800` 与 `1440×900` 人工截图验收，无页面级横向溢出。

### 6.2 记一笔（主责 B，数据接口由 C/A 提供）

- [ ] 标题区 AI 自然语言输入（明确“交互演示，当前未接入真实模型”或“尚未开放”，不发起网络请求，不覆盖左侧栏，聚焦金额框时收起）。
- [ ] 内容区双栏：中央表单独立滚动 + 底部保存操作栏仅归属中央表单；右侧上下文栏内容区 sticky。
- [ ] 字段完整顺序：支出/收入分段（方向键切换）→ 大字号等宽金额 → 用途 → 标签式分类选择器 → 发生日期日历 → 可选时间轮盘（清除显示“仅日期”，不显示 `00:00`）→ 多选标签输入器（IME 组合保护/250ms 回退，最多 10 个）→ 支付方式（`PaymentMethod` + 未指定）→ 备注（500 字计数）。
- [ ] 切换收支导致分类不兼容时清空分类并弹出顶部 3 秒轻提示。
- [ ] 分类/标签选择器按 `MetadataUsageService.allCategoryUsageCounts()` 频次降序（同次按中文 Collator），支持搜索高亮、内联创建浮层（预填搜索词、默认图标/颜色调色板、自动选中）、同名停用项拦截并引导管理。
- [ ] 右侧上下文栏消费 `EntryOverviewView`：本月概览、1–12 月支出迷你柱图、最近 4 条只读账单。
- [ ] 最近账单原位浮层展开（右栏内居中、不覆盖锚点首行、不推挤其他行、不向左侵入表单），仅提供“查看详情”和“编辑账单”，不提供删除。
- [ ] 草稿状态胶囊（未保存 / 草稿已保存 / 最近保存成功 / 保存失败）、离开/关闭时“保存 / 不保存”确认；新增成功后清空金额/用途/备注/标签，保留日期与收支类型；提交成功但草稿清理失败时锁住重复提交并支持重试清理。

### 6.3 账单详细（B 主页面，C 主图表自绘组件与统计服务）

- [ ] 双向返回上下文条（从记一笔最近账单跳转而来时展示“← 返回记一笔并恢复展开”）。
- [ ] 外层时间范围控件（居中一体化双日历：年月可编辑、固定 6 行高度、丝带圆角连接、反向选择清空双端点并提示、草稿态须点“应用日期范围”生效、支持清空回全范围）与顶部外层收支结余摘要。
- [ ] 图表 1（C 实现）：总览柱状图、右上角 `自动` 标记 + `年/月/周` 切换（单日强制 `DAY` 并禁用切换）、底部居中 `‹ 周期 ›` 导航（到达外层端点变灰禁用不隐藏）、柱体点击同步写入唯一 `query.types`、单日选中柱内占比高亮。
- [ ] 图表 2（C 实现）：全年每日消费热力点阵、右上角 `收/支/总` 与公共筛选 `types` 共享唯一状态、总模式采用净支出红/持平蓝/净收入绿图例、悬停展示日期/收入/支出/净额、点击日期移动锚点并筛选当天。
- [ ] 公共筛选栏：类型多选、复用分类多选（无创建）、复用标签多选（无创建）、导入批次胶囊筛选、关键词搜索（IME 保护）、“清除筛选”（不清外层时间范围）。
- [ ] 5 种排序下拉（时间排序保持日期分组；金额排序自动切普通列表并提示“按金额排序时不按日期分组”）+ 列表上方“当前选中范围合计”。
- [ ] 日期分组列表（标题只显完整日期、相对日与笔数，不显金额合计；未知时间显示“未记录时间”；区分“当前周期还没有账单”与“没有符合筛选的账单”）。
- [ ] 页面级无背景日期导航轨（固定右缘、月份分隔、水波悬停气泡、点击定位高亮 2 秒且不改筛选、与整页滚动双向同步；若 Swing 效果不稳定按规格 §15 回退垂直进度条）。
- [ ] 居中编辑账单弹层（基于最新快照与 `baseRevision`，无草稿，未保存修改关闭询问“继续编辑 / 放弃修改”，允许保留原停用项，保存后保持滚动位置，不符合筛选时顶部明确提示并可查看/清除筛选）。
- [ ] 账单删除流程（每行删除按钮 → 影响摘要确认弹层 → `DeleteBillCommand` 携带 `baseRevision` → 成功后所有图表重算、删除当组最后一笔立即移除空日期组）。

### 6.4 导入账单（C 核心算法，A 原子提交审查，B 四阶段 UI）

- [ ] 顶部四阶段步骤条 + 1–3 阶段“取消导入”（提交期间不可取消，等待结果）。
- [ ] 阶段 1 选文件：支付宝/微信来源切换、拖入或选择 `.csv`、拦截 `.xls`/`.xlsx`；选中后**完全隐藏拖入区**，改显文件信息卡（文件名、大小、来源、移除、继续）。
- [ ] 阶段 2 确认导入信息：展示系统自动识别结果（成功项打勾，必填失败项高亮“需要确认”供人工选列）、前 3 行脱敏样例、胶囊滑块式 AI 增强开关（记住上次选择于 `ui-preferences.json`，新用户默认关闭；V1.0 不可用时自动回退普通导入并明示原因）。
- [ ] 阶段 3 逐行预览与处理：单一主状态区（状态筛选切页 + 批量决策栏）、单一勾选模型、精简 6 列（选择、日期、金额、用途、分类、状态）+ 可展开行详情（收支、时间、支付方式、备注、分类对比、原始行号）、行内修正日期/金额/用途实时重校验、冲突与待决策行批量处理（采用文件 / 采用 AI / 指定其他分类 / 使用默认分类）、无效行批量跳过、疑似重复默认不选但可明确保留。
- [ ] 提交校验：存在未处理冲突/待决策项或已选无效行或选中有效数为 0 时阻止提交；账本 revision 变化返回 `IMPORT_PREVIEW_STALE` 刷新复核；保存失败零部分写入且保留预览。
- [ ] 阶段 4 结果页：展示成功写入、疑似重复跳过/总跳过、无效行跳过、用户保留重复及计数等式校验；提供“查看导入批次”（携带 `importBatchId` 跳转账单详细并定位批次最新发生日）、“继续导入”、“返回账单详细”。

### 6.5 分类/标签管理与失效引用清理（主责 B，服务由 A 提供）

- [ ] 居中 `MetadataManagerDialog`（分类 / 标签双 Tab，按中文 Collator 稳定排序，启用与停用同序列展示，附引用数与停用标记）。
- [ ] 支持新增、改名、修改范围（范围收窄不兼容历史账单时拒绝）、启用/停用（默认分类禁止停用/删除）、设置默认收入/支出分类（`setDefaultCategories` 原子保存）。
- [ ] 删除分类确认弹层（显示引用数与可展开受影响账单清单，有引用时默认按类型迁移至默认分类，支持改选启用且兼容替代项）；删除标签确认弹层（原子清除全部账单引用）。
- [ ] 关闭管理弹层后立即刷新所有选择器与记一笔表单（若原选分类/标签已停用或删除则清空对应项并轻提示，不丢其他字段）。
- [ ] 保留并美化专用 `ReferenceCleanupView` 清理弹层：单笔即时提交 + 多笔最多 500 笔一次提交；遵循 P1-1 固定规则（原分类停用时强制选择启用且兼容替代分类）。

### 6.6 DEV-15 生命周期、锁与异常恢复（A 主导，B 配合界面）

- [ ] 启动顺序：解析 `AppPaths` → 获取 `InstanceLock` → 检查主文件/备份/tmp/recovery → 有效加载或首次初始化 / 进入恢复诊断界面。
- [ ] 恢复诊断弹窗覆盖：锁冲突、主文件损坏且备份有效（展示备份时间与缺损风险，确认后归档原件至 `recovery/` 并恢复）、主文件与备份双损坏（保留现场、提供重试/退出/显式新建）、版本过高拒绝可写加载。
- [ ] 受控退出：先执行记一笔草稿离开拦截 → 等待后台写入（账单/元数据/导入/清理）完成 → 落盘视图偏好与 UI 偏好 → 注销 EDT 监听器 → 释放 `InstanceLock` 并退出。

---

## 7. 角色分工与交叉评审

| 角色 | 账号 | 主责范围与写入包 | 明确不承担 |
|---|---|---|---|
| **成员 A：数据与业务** | `@CharOvO` | `domain.model`、`domain.validation`、`application.bill/metadata/commit/preferences`、`infrastructure.persistence`、`bootstrap`（含 `AppContext`、`AppPaths`、`InstanceLock`、`StartupRecoveryService`）；导入原子提交审查 | 不在 UI 写临时查询；不把 Web 展示字段塞进持久化实体 |
| **成员 B：主界面与交互** | `@qwxy319` | `ui`（除 `ui.component.statistics` 外全部页面、壳层、通用选择器/日历/轮盘/弹层、导航与返回上下文、`BillsPageState`、恢复诊断弹窗） | 不在 UI 自行过滤全量账单或计算统计金额/分桶/重复指纹 |
| **成员 C：统计、图表与导入** | `@rogel-stone` | `domain.statistics`、`application.query`、`application.statistics`、`application.importing`、`infrastructure.importer`、`ui.component.statistics`（柱状图与热力点阵自绘组件） | 不直接写 `data.json`；不在图表组件内持有页面导航或筛选副本 |

**必须双人评审的变更**：

1. 领域实体、枚举、`Settings`、JSON 结构与 `schemaVersion`（A+C）。
2. 第 5 章全部共享契约：查询、统计、图表回调、导入、UI 偏好与返回上下文（A+B+C）。
3. 事务提交、`revision` 校验、批量引用清理与导入原子提交（A+C）。
4. 跨页返回上下文、草稿崩溃幂等、单实例锁与启动恢复矩阵（A+B）。
5. 账单详细页是否存在第二套本地过滤/聚合算法（B+C）。

**唯一写入边界**：

- UI 不得直接调用 `CommitCoordinator.commit` 构造候选 `AppData`，也不得直接修改 `AppSnapshot`。
- 业务写入只经 `BillService`、`MetadataService`、`SettingsService`、`ImportService`；草稿只经 `EntryDraftService`；偏好只经 `UiPreferencesStore`。
- `CommitCoordinator.commit` 的公开可见性仅可由 `application` 层服务和导入原子提交使用；若 Java 包边界无法限制，必须在代码评审和测试中禁止 `ui` 包导入该调用。
- UI 需要编辑回显时，仍按 `billId` 从最新已提交 `AppSnapshot` 读取只读对象，并携带 `baseRevision`；这不等于允许 UI 构造写候选。
- UI 读取元数据目录统一走 `MetadataUsageService.catalog()`，读取导入批次统一走 `ImportQueryService`，不得再从快照拼第二套目录。

**旧 DEV-08/DEV-09 类型迁移政策**：

- `BillQuery`、`BillView`、`QueryService`、`StatisticsContext`、`StatisticsView` 原位升级，**不保留同名旧版**。
- 删除 `temporaryType`、单值 `type` / `categoryId` 与无外层范围的旧构造器；旧测试迁移为多选、外层范围和排序测试。
- G1 完成后以编译错误驱动所有调用方迁移，禁止用临时 DTO 或适配器长期并行维护两套筛选/统计契约。

---

## 8. 实施阶段、分支整合与出口条件

### 8.1 分支整合策略（G0 执行）

1. 以当前 `origin/main`（`785ff31`）为唯一主干基线。
2. 成员 C 将 `origin/feature/dev-08-query-dto` 与 `origin/feature/dev-09-period-buckets` 的有效实现合并到新的契约升级分支（如 `feature/g2-query-statistics-v12`），按本文第 5.1–5.2 章重构并保留可复用单测；旧 `dev-08`/`dev-09`/`dev-10` 分支在重构合入 `main` 后归档关闭，不再并行维护旧契约。
3. G0 同步清理 [development.md](development.md)、[decisions.md](decisions.md)、[collaboration.md](collaboration.md) 中的过期口径。

### 8.2 阶段排期与依赖

| 阶段 | 目标 | 主责 | 前置 | 出口条件 |
|---|---|---|---|---|
| **G0 基线冻结** | 签字确认本文契约，同步清理旧文档口径，确定分支基线 | 全员 | 无 | 只有一套设计/接口基线，三方确认第 5 章契约 |
| **G1 契约落码** | 落盘第 5 章全部接口/DTO 骨架与 `AppPaths.uiPreferencesFile()`、`MetadataUsageService` 批量频次接口 | A+C（B 评审） | G0 | 契约代码编译通过，单测全绿 |
| **G2 查询统计与图表组件** | 升级实现 `QueryService`、`StatisticsService`（含 `EntryOverviewView`）及 `ui.component.statistics` 双图表自绘组件 | C | G1 | 多选、三口径聚合、净收支热力图、5 种排序、边界与命中测试全通过 |
| **G3 全局壳层与通用组件** | Windows 顶部栏、可折叠侧栏、AI 占位、`UiPreferencesStore`、视觉 token、分类选择器、标签输入器、单日期/双日历/时间轮盘、管理与清理弹层 | B（A 供偏好存储） | G1 | `1280×800` 与 `1440×900` 无横向溢出，通用组件交互通过人工验收 |
| **G4 记一笔整改** | 双栏布局、标题区 AI 占位、右侧栏接入 `EntryOverviewView`、原位展开与草稿闭环 | B | G2、G3 | 新增/草稿/离开确认/右栏刷新闭环通过 |
| **G5 账单详细整改** | 外层范围、集成 C 双图表、唯一类型状态、筛选排序、日期分组、导航轨、居中编辑弹层、删除确认、双向返回上下文与 `requestId` 防乱序 | B+C（A 供 `SettingsService`） | G2、G3 | 三区域同口径联动，UI 无第二套过滤/聚合代码 |
| **G6 导入闭环** | CSV 解析/自动列识别、四阶段流程、行内重校验、冲突批处理、原子提交、结果页与批次跳转 | A+B+C | G1、G2、G5 | 失败零部分写入，过期预览返回 `IMPORT_PREVIEW_STALE`，计数等式与批次跳转通过 |
| **G7 生命周期（DEV-15）** | `InstanceLock`、`StartupRecoveryService`、恢复诊断界面与受控退出 | A+B | G5 | 锁竞态、备份恢复、双损坏保护、受控退出全部验收通过 |
| **G8 全量验收（DEV-16）** | 全量自动测试、全页双尺寸 GUI 验收、过期文案清零、打包与另一台 JDK 21 机器演示 | 全员 | G1–G7 | `.\mvnw.cmd clean verify` 通过，新机器演示与文档核对通过 |

```text
G0 -> G1
G1 -> G2 (C) & G3 (B) 并行
G2 + G3 -> G4 (B) & G5 (B+C)
G1 + G2 + G5 -> G6 (A+B+C)
G5 -> G7 (A+B)
G1..G7 -> G8 (全员)
```

---

## 9. 测试与验证标准

### 9.1 自动测试必测项

- **查询与排序**：同维度 OR / 不同维度 AND / 空集合不限制；类型、分类、标签、关键词、导入批次组合；5 种 `BillSortKey` 稳定排序与平手回退规则。
- **统计与三口径聚合**：`outerSummary` 与 `buckets` 不随单选收/支归零；`calendarDays` 与 `list` 严格受完整 `query` 约束；`DAY/WEEK/MONTH/YEAR` 自动粒度与边界裁剪；闰年、跨年周、空桶、分母为 0；热力图 TOTAL 净支出/净收入/持平/无记录分类与最大值分母。
- **C 审计四项**：`lastCalendarMetric` 初始化映射为 `EXPENSE/INCOME/TOTAL → {EXPENSE}/{INCOME}/{}`，回写只由 `derivedCalendarMetric()` 生成；`lastCategoryId` 多选恢复只回存排序首个并在重开时提示；`{INCOME,EXPENSE}` 构造时规范化为空集且不触发筛选标记；裁剪后柱桶并集恰好等于 `periodWindow.clippedRange`、首尾不完整桶保留、空桶保留。
- **记一笔右侧栏与频次**：`EntryOverviewView` 当月汇总、12 月支出数组与最近 4 条排序；`allCategoryUsageCounts` 频次排序与中文 Collator 稳定性。
- **业务与事务**：`submissionId` 幂等、内容冲突、重启后幂等；`baseRevision` 过期返回 `STALE_SNAPSHOT`；分类删除迁移、标签删除清理、默认分类保护、P1-1 停用分类清理校验；通知失败不将已提交误报为失败。
- **导入**：CSV 引号逗号与字段换行、BOM、非法 `.xlsx` 拒绝；行内编辑重校验；库内与文件内重复；零条导入拒绝、`IMPORT_PREVIEW_STALE`、保存失败零部分写入；计数等式与 `retainedDuplicateCount`/`duplicateSkippedCount`。
- **偏好与生命周期**：`ui-preferences.json` 损坏回退默认值且不阻塞启动、不改账本 `revision`；单实例锁竞态、恢复期间持锁、备份恢复归档原件且不覆盖旧文件、恢复失败保留现场；草稿与账单跨文件崩溃间隙进入 `BILL_COMMITTED_CLEANUP_PENDING`，禁止重复提交。
- **读取与装配**：`MetadataUsageService.catalog()` 的目录/默认分类/usageCount 同 revision、`DisplayNameOrder` 排序稳定、停用项完整返回；`ImportQueryService` 批次胶囊与结果页定位数据完整；`AppContext` 不含可空生产服务，`EntryDraftService` 从统一装配注入。
- **导入细节**：`.xlsx` 即使在 `ImportFileType` 中存在也返回 `UNSUPPORTED_FORMAT`；去重指纹字段固定且编辑后重算；支付方式缺失保持 null；行状态优先级和 `accepted/skipped/invalid/duplicate` 计数等式全部有断言。
- **设置边界**：默认分类只走 `MetadataService.setDefaultCategories`，视图偏好只走 `SettingsService`；离开账单页保存失败保留筛选；`STALE_SNAPSHOT` 不自动覆盖新偏好。

### 9.2 GUI 人工验收必测项

- `1280×800` 与 `1440×900` 三主页面 + 管理/清理/编辑弹层截图对照。
- 左侧栏折叠/展开前后状态不变；折叠态 AI 悬停展开面板与键盘可达；全应用焦点环与 Esc 逐层关闭。
- 记一笔新增、切收支顶部 3 秒轻提示、分类/标签搜索高亮与内联创建、同名停用项拦截、IME 输入、时间清除显示“仅日期”、最近账单原位展开与双向返回上下文恢复。
- 账单详细双日历反向清空与显式应用、外层端点禁用箭头、柱图/热力图/筛选三方唯一类型同步、单日占比高亮、日期导航轨水波与定位、金额排序切普通列表、居中编辑弹层（保存后不符合筛选提示）、删除账单与空日期组移除。
- 导入选文件隐藏拖入区、自动识别与必填项人工确认、AI 不可用自动回退、冲突批处理、提交失败保留预览、结果页跳转查看导入批次。
- 失效引用横幅关闭与重启再提示、专用清理页单笔与批量清理；锁冲突提示、损坏备份恢复弹窗与受控退出等待写入。

### 9.3 构建与交付验收

- `.\mvnw.cmd clean verify` 全部通过（0 失败、0 错误）。
- 打包产物主 JAR 与 `target/lib/` 完整；`--help`（退出 0）和非法 `--data-dir`（退出 2）行为符合说明。
- 新数据目录首次启动、重启加载、备份恢复与锁冲突均有实测记录。
- 复制到另一台 JDK 21 Windows 机器完成完整演示。

---

## 10. 变更与关闭规则

- **错误码到 UI 行为必须唯一**：

| code | 保留输入/预览 | 刷新最新快照 | 允许直接重试 | 页面动作 |
|---|---|---|---|---|
| `VALIDATION_ERROR` | 是 | 否 | 是 | 标注字段或行，不离开 |
| `NOT_FOUND` | 是 | 是 | 否 | 刷新列表，返回列表 |
| `REFERENCE_CONFLICT` | 是 | 是 | 用户改选后 | 展示影响摘要与替代项 |
| `STALE_SNAPSHOT` | 是 | 是 | 重新确认后 | 不自动重放 |
| `SUBMISSION_CONFLICT` | 是 | 是 | 否 | 明示已提交且内容不同 |
| `IMPORT_PREVIEW_STALE` | 是 | 是 | 重新预览后 | 刷新复核并要求重新确认 |
| `STORAGE_READ_FAILED` | 是 | 视情况 | 是 | 重试/进入恢复诊断 |
| `STORAGE_WRITE_FAILED` | 是 | 否 | 是 | 保留输入，允许修正权限后重试 |
| `UNSUPPORTED_FORMAT` | 是 | 否 | 更换文件后 | 返回选文件/映射步骤 |
| `UNSUPPORTED_VERSION` | 是 | 否 | 否 | 只读拒绝可写加载 |
| `INSTANCE_LOCKED` | 是 | 否 | 是 | 展示锁路径，禁止可写启动 |
| `BUSY` | 是 | 否 | 是 | 稍后重试，不重复提交 |
| `INTERNAL_ERROR` | 是 | 视情况 | 是 | 通用错误提示并保留现场 |

- `IMPORT_PREVIEW_STALE` 与 `STALE_SNAPSHOT` 不可互换：前者要求刷新导入预览并重新确认，后者要求刷新页面所见快照后由用户重新操作。
- “账单已提交但草稿清理失败”必须进入 `BILL_COMMITTED_CLEANUP_PENDING`，禁止再次提交，仅允许重试清理；不得误报为普通 `STORAGE_WRITE_FAILED` 后让用户重复新增。
- 任一阶段或任务只有同时满足：**正常流程可用 + 错误反馈完整 + 重启持久化正确 + 针对性自动测试 + 文档/接口同步 + 非作者评审通过**，方可关闭。
- 纯视觉调整可不新增自动测试，但必须附 `1280×800` 与 `1440×900` 双尺寸 GUI 证据。
- 每次阶段出口必须同步更新 [development.md](development.md) 第 13.5 / 17 节与 [starflow-ui-spec.md](design/starflow-ui-spec.md) 第 17 节实施状态，禁止用设计稿或原型截图冒充 Java 已实现证据。
- 本文件新增的共享接口、DTO、枚举、错误行为和状态机属于 G0/G1 冻结契约；任何字段、方法名或语义变化必须先同步 [development.md](development.md)、[decisions.md](decisions.md) 与 [UI 规格](design/starflow-ui-spec.md)，再由 A/B/C 双人评审。
