/* ==========================================================================
   星记 StarFlow — “账单详细”页面模块
   层级：外层时间范围 + 摘要 → 左右双图表（总览柱状图[年][月][周] + 底部 ‹ 2026-11 ›；每日消费热力点阵[收][支][总]）
        → 公共筛选（与图表 2 收支总共享唯一状态） → 排序 → 日期分组列表 + 页面级无背景日期导航轨
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};
  const { icon } = window.StarFlow.Icons;
  const { DEMO_TODAY, PAYMENT_METHODS } = window.StarFlow.MockData;
  const Domain = window.StarFlow.Domain;
  const Components = window.StarFlow.Components;

  let activeRailDate = null;
  let railHoverTimer = null;
  let flashBillId = null;
  let flashDateGroup = null;
  let outOfFilterEditedBill = null;
  let chartTooltipEl = null;
  let railTooltipEl = null;

  function createInitialBillsViewState() {
    return {
      outerRange: null,          // { start, end } | null（清空=全范围）
      granularityOverride: null, // 'YEAR' | 'MONTH' | 'WEEK' | null（null=按跨度自动粒度）
      anchorDate: DEMO_TODAY,    // 2026-11-30
      selection: { kind: 'NONE' }, // NONE | BAR | DAY
      sortKey: 'occurredDesc',
      query: {
        types: [], // 唯一类型状态：[] 或 ['EXPENSE','INCOME'] = 总；['INCOME'] = 收；['EXPENSE'] = 支
        categoryIds: [],
        tagIds: [],
        keyword: '',
        importBatchId: null
      }
    };
  }

  function ensureChartTooltip() {
    if (!chartTooltipEl) {
      chartTooltipEl = document.createElement('div');
      chartTooltipEl.className = 'rail-hover-tooltip hidden';
      document.body.appendChild(chartTooltipEl);
    }
    return chartTooltipEl;
  }

  function hideChartTooltip() {
    if (chartTooltipEl) chartTooltipEl.classList.add('hidden');
  }

  function ensureRailTooltip() {
    if (!railTooltipEl) {
      railTooltipEl = document.createElement('div');
      railTooltipEl.className = 'rail-hover-tooltip hidden';
      document.body.appendChild(railTooltipEl);
    }
    return railTooltipEl;
  }

  function hideRailTooltip() {
    if (railTooltipEl) railTooltipEl.classList.add('hidden');
  }

  function formatMultiOverflowLabel(prefix, selectedIds, mapObj) {
    if (!selectedIds || selectedIds.length === 0) {
      return `<span>${prefix}：全部</span>`;
    }
    const names = selectedIds.map((id) => mapObj.get(id)?.name || '未知');
    const shown = names.slice(0, 2).map((n) => Domain.escapeHtml(n)).join('、');
    const extra = names.length - 2;
    return `
      <span>${prefix}：${shown}</span>
      ${extra > 0 ? `<span class="overflow-count-badge">+${extra}</span>` : ''}
    `;
  }

  function renderBillsPage(preserveScroll = false) {
    const app = window.StarFlow.App;
    const mainStage = document.getElementById('mainStage');
    const prevScrollTop = preserveScroll && mainStage ? mainStage.scrollTop : null;

    const pageEl = document.getElementById('pageBills');
    const bv = app.state.billsView;
    const view = Domain.computeBillsPageView(app.state.data, bv);

    const outerText = view.effectiveOuter.isCustom
      ? `${view.effectiveOuter.start} → ${view.effectiveOuter.end}`
      : `全范围（${view.effectiveOuter.start} → ${view.effectiveOuter.end}）`;

    const activeBatch = bv.query.importBatchId
      ? app.state.data.importBatches.find((b) => b.id === bv.query.importBatchId)
      : null;

    const autoModeLabel = view.autoMode === 'YEAR' ? '年'
      : view.autoMode === 'MONTH' ? '月'
      : view.autoMode === 'WEEK' ? '周' : '日';

    pageEl.innerHTML = `
      <div class="bills-page-wrap">
        ${outOfFilterEditedBill ? `
          <div class="inline-banner warn" role="status">
            <span>${icon('info')} 账单“<strong>${Domain.escapeHtml(outOfFilterEditedBill.purpose)}</strong>”已保存，但不符合当前筛选或时间范围，未强行插入当前列表。</span>
            <div style="display:flex;gap:8px;flex-shrink:0;">
              <button type="button" class="btn btn-sm btn-soft" id="btnLocateHiddenBill">查看该账单</button>
              <button type="button" class="btn btn-sm" id="btnClearForHiddenBill">清除筛选</button>
              <button type="button" class="icon-btn" id="btnDismissHiddenNotice" aria-label="关闭提示">${icon('close')}</button>
            </div>
          </div>
        ` : ''}

        <!-- 1. 最外层时间范围 + 摘要（摘要固定按最外层范围计算） -->
        <section class="surface-card bills-outer-range-bar" aria-label="外层时间范围与收支摘要">
          <div class="outer-range-top-row">
            <div style="display:flex;align-items:center;gap:10px;flex-wrap:wrap;">
              <h1 id="billsPageTitle" class="page-title" style="font-size:20px;margin-right:4px;">账单详细</h1>
              <span style="font-size:13px;font-weight:600;color:var(--text-secondary);">时间范围</span>
              <button
                type="button"
                id="btnOpenDualRange"
                class="filter-chip-btn num ${view.effectiveOuter.isCustom ? 'has-value' : ''}"
                aria-haspopup="dialog"
              >
                ${icon('calendar')}
                <span>${Domain.escapeHtml(outerText)}</span>
                <span aria-hidden="true">▾</span>
              </button>
              ${view.effectiveOuter.isCustom ? `
                <button type="button" class="btn btn-sm btn-ghost" id="btnClearOuterRange">清空时间范围</button>
              ` : ''}
            </div>

            <span style="font-size:12px;color:var(--text-tertiary);">
              外层时间范围统一约束下方双图表与明细列表
            </span>
          </div>

          <div class="outer-range-summary-row" aria-label="最外层时间范围收支结余汇总">
            <div class="outer-summary-item">
              <span>收入</span>
              <strong style="color:var(--income);">${Domain.formatYuan(view.outerSummary.incomeCent)}</strong>
            </div>
            <div class="outer-summary-item">
              <span>支出</span>
              <strong style="color:var(--expense);">${Domain.formatYuan(view.outerSummary.expenseCent)}</strong>
            </div>
            <div class="outer-summary-item">
              <span>结余</span>
              <strong style="color:var(--text-primary);">${Domain.formatYuan(view.outerSummary.balanceCent)}</strong>
            </div>
          </div>
        </section>

        <!-- 2. 左右双图表 -->
        <div class="charts-grid">
          <!-- 图表 1：总览柱状图（右上角 年/月/周 + 自动标记；底部居中 ‹ 2026-11 ›） -->
          <section class="surface-card chart-card" aria-label="总览柱状图">
            <div class="chart-card-head">
              <div>
                <div class="chart-title">总览柱状图</div>
                <div class="chart-sub">
                  ${view.singleDayForced
                    ? '单日范围固定按日展示'
                    : bv.selection.kind === 'DAY'
                      ? `已选单日 ${bv.selection.date}（柱内深蓝表示当日占比）`
                      : bv.selection.kind === 'BAR'
                        ? `已选区间 ${bv.selection.start} → ${bv.selection.end}`
                        : `当前粒度：${view.effectiveMode === 'YEAR' ? '年' : view.effectiveMode === 'MONTH' ? '月' : '周'}${view.isAutoGranularity ? '（自动匹配）' : `（手动，自动推荐为${autoModeLabel}）`}`}
                </div>
              </div>

              <div class="chart-head-controls">
                <button
                  type="button"
                  id="btnAutoGranularity"
                  class="auto-granularity-pill ${view.isAutoGranularity ? 'is-auto' : 'can-reset'}"
                  aria-pressed="${view.isAutoGranularity}"
                  title="${view.isAutoGranularity ? `已按 ${view.spanDays} 天跨度自动选择粒度` : '点击恢复自动粒度'}"
                >自动</button>

                <div class="segmented-control" id="billsModeSeg" role="radiogroup" aria-label="图表粒度切换">
                  <button
                    type="button"
                    role="radio"
                    aria-checked="${view.effectiveMode === 'YEAR'}"
                    class="seg-btn ${view.effectiveMode === 'YEAR' ? 'active' : ''}"
                    data-view-mode="YEAR"
                    style="min-height:26px;padding:0 10px;font-size:12px;"
                    ${view.singleDayForced ? 'disabled title="单日范围仅支持按日展示"' : ''}
                  >年</button>
                  <button
                    type="button"
                    role="radio"
                    aria-checked="${view.effectiveMode === 'MONTH'}"
                    class="seg-btn ${view.effectiveMode === 'MONTH' ? 'active' : ''}"
                    data-view-mode="MONTH"
                    style="min-height:26px;padding:0 10px;font-size:12px;"
                    ${view.singleDayForced ? 'disabled title="单日范围仅支持按日展示"' : ''}
                  >月</button>
                  <button
                    type="button"
                    role="radio"
                    aria-checked="${view.effectiveMode === 'WEEK'}"
                    class="seg-btn ${view.effectiveMode === 'WEEK' ? 'active' : ''}"
                    data-view-mode="WEEK"
                    style="min-height:26px;padding:0 10px;font-size:12px;"
                    ${view.singleDayForced ? 'disabled title="单日范围仅支持按日展示"' : ''}
                  >周</button>
                </div>
              </div>
            </div>

            <div class="chart-svg-wrap" id="barChartMount">
              ${buildBarChartSvg(view, bv)}
            </div>

            <div class="chart-period-footer" aria-label="子周期导航">
              <button
                type="button"
                class="period-arrow-btn"
                id="btnPeriodPrev"
                aria-label="上一周期"
                ${view.periodInfo.canStepPrev ? '' : 'disabled title="已到达外层时间范围起点"'}
              >${icon('chevronLeft')}</button>
              <span class="period-label" id="chartPeriodNavLabel">${Domain.escapeHtml(view.periodInfo.navLabel)}</span>
              <button
                type="button"
                class="period-arrow-btn"
                id="btnPeriodNext"
                aria-label="下一周期"
                ${view.periodInfo.canStepNext ? '' : 'disabled title="已到达外层时间范围终点"'}
              >${icon('chevronRight')}</button>
              ${bv.selection.kind !== 'NONE' ? `
                <button type="button" class="link-btn" id="btnClearChartSel" style="font-size:12px;min-height:24px;">恢复全周期</button>
              ` : ''}
            </div>
          </section>

          <!-- 图表 2：每日消费热力点阵（右上角 收 / 支 / 总，与公共筛选类型共享唯一状态） -->
          <section class="surface-card chart-card" aria-label="每日消费热力点阵">
            <div class="chart-card-head">
              <div>
                <div class="chart-title">每日消费热力点阵</div>
                <div class="chart-sub">${view.anchorYear}年 · 当前联动子范围 ${Domain.escapeHtml(view.activeRange.start)} → ${Domain.escapeHtml(view.activeRange.end)}</div>
              </div>

              <div class="segmented-control" id="heatmapMetricSeg" role="radiogroup" aria-label="热力点阵收支类型切换">
                <button
                  type="button"
                  role="radio"
                  aria-checked="${view.derivedMetric === 'INCOME'}"
                  class="seg-btn seg-income ${view.derivedMetric === 'INCOME' ? 'active' : ''}"
                  data-cal-metric="INCOME"
                  style="min-height:26px;padding:0 10px;font-size:12px;"
                  title="仅看收入（与下方类型筛选同步）"
                >收</button>
                <button
                  type="button"
                  role="radio"
                  aria-checked="${view.derivedMetric === 'EXPENSE'}"
                  class="seg-btn seg-expense ${view.derivedMetric === 'EXPENSE' ? 'active' : ''}"
                  data-cal-metric="EXPENSE"
                  style="min-height:26px;padding:0 10px;font-size:12px;"
                  title="仅看支出（与下方类型筛选同步）"
                >支</button>
                <button
                  type="button"
                  role="radio"
                  aria-checked="${view.derivedMetric === 'TOTAL'}"
                  class="seg-btn ${view.derivedMetric === 'TOTAL' ? 'active' : ''}"
                  data-cal-metric="TOTAL"
                  style="min-height:26px;padding:0 10px;font-size:12px;"
                  title="收支净额分布/全部类型（红为净支出、绿为净收入，与下方类型筛选同步）"
                >总</button>
              </div>
            </div>

            <div class="chart-svg-wrap" id="heatmapMount">
              ${buildAnnualHeatmapSvg(view, bv)}
            </div>

            <div class="heatmap-footer-note">
              <span>点击范围内任意日期可同步查看当日占比与明细</span>
              <span>外层范围外日期已禁用</span>
            </div>
          </section>
        </div>

        <!-- 3. 公共筛选 + 4. 排序与当前选中范围合计 -->
        <section class="surface-card filter-panel-card" aria-label="公共筛选与排序控制栏">
          <div class="public-filters-row">
            <div class="filter-controls-left">
              <span style="font-size:12.5px;color:var(--text-secondary);font-weight:600;">筛选</span>

              <button
                type="button"
                class="type-toggle-pill ${bv.query.types.includes('INCOME') ? 'active-income' : ''}"
                data-filter-type="INCOME"
                aria-pressed="${bv.query.types.includes('INCOME')}"
              >收入</button>
              <button
                type="button"
                class="type-toggle-pill ${bv.query.types.includes('EXPENSE') ? 'active-expense' : ''}"
                data-filter-type="EXPENSE"
                aria-pressed="${bv.query.types.includes('EXPENSE')}"
              >支出</button>

              <button
                type="button"
                id="btnFilterCatPopover"
                class="filter-chip-btn ${bv.query.categoryIds.length > 0 ? 'has-value' : ''}"
                aria-haspopup="dialog"
              >
                ${formatMultiOverflowLabel('分类', bv.query.categoryIds, view.categoryMap)}
                <span aria-hidden="true">▾</span>
              </button>

              <button
                type="button"
                id="btnFilterTagPopover"
                class="filter-chip-btn ${bv.query.tagIds.length > 0 ? 'has-value' : ''}"
                aria-haspopup="dialog"
              >
                ${formatMultiOverflowLabel('标签', bv.query.tagIds, view.tagMap)}
                <span aria-hidden="true">▾</span>
              </button>

              ${activeBatch ? `
                <span class="tag-pill" style="background:var(--brand-soft);border-color:var(--brand-border);color:var(--brand);">
                  <span>导入批次：${Domain.escapeHtml(activeBatch.fileName)}</span>
                  <button type="button" class="tag-pill-remove" id="btnClearBatchFilter" aria-label="移除导入批次筛选">×</button>
                </span>
              ` : ''}
            </div>

            <div style="display:flex;align-items:center;gap:8px;">
              <div style="position:relative;width:228px;">
                <input
                  type="search"
                  id="billsKeywordInput"
                  class="text-input"
                  style="height:34px;padding-left:32px;font-size:13px;"
                  placeholder="搜索用途、备注、分类或标签…"
                  value="${Domain.escapeHtml(bv.query.keyword)}"
                  aria-label="关键词搜索账单"
                />
                <span style="position:absolute;left:9px;top:8px;color:var(--text-tertiary);pointer-events:none;">${icon('search')}</span>
              </div>

              <button
                type="button"
                id="btnClearPublicFilters"
                class="btn btn-sm ${view.hasAnyActiveFilter ? 'btn-soft' : 'btn-ghost'}"
                ${view.hasAnyActiveFilter ? '' : 'disabled'}
              >清除筛选</button>
            </div>
          </div>

          <div class="sort-status-row" style="padding-top:8px;border-top:1px solid var(--border);">
            <div style="display:flex;align-items:center;gap:12px;flex-wrap:wrap;">
              <label for="billsSortSelect" style="font-size:12.5px;color:var(--text-secondary);">排序：</label>
              <select id="billsSortSelect" class="select-input" style="width:164px;height:32px;font-size:13px;padding:0 10px;">
                <option value="occurredDesc" ${bv.sortKey === 'occurredDesc' ? 'selected' : ''}>最新发生（默认）</option>
                <option value="occurredAsc" ${bv.sortKey === 'occurredAsc' ? 'selected' : ''}>最早发生</option>
                <option value="createdDesc" ${bv.sortKey === 'createdDesc' ? 'selected' : ''}>最近添加</option>
                <option value="amountDesc" ${bv.sortKey === 'amountDesc' ? 'selected' : ''}>金额从高到低</option>
                <option value="amountAsc" ${bv.sortKey === 'amountAsc' ? 'selected' : ''}>金额从低到高</option>
              </select>

              ${view.flatMode ? `
                <span class="flat-sort-notice" role="status">
                  ${icon('info')}
                  <span>按金额排序时不按日期分组</span>
                </span>
              ` : ''}
            </div>

            <div class="num" style="font-size:12.5px;color:var(--text-secondary);">
              当前选中范围合计：收入 <strong style="color:var(--income);">${Domain.formatYuan(view.subRangeSummary.incomeCent)}</strong>
              · 支出 <strong style="color:var(--expense);">${Domain.formatYuan(view.subRangeSummary.expenseCent)}</strong>
              · 共 <strong>${view.listBills.length}</strong> 笔
            </div>
          </div>
        </section>

        <!-- 5. 日期分组列表 -->
        ${renderBillsListSection(view)}
      </div>
    `;

    // 6. 页面级无背景日期导航轨（固定在页面右侧，管理整页滚动）
    renderPageLevelDateRail(view);
    bindBillsPageEvents(view);

    if (prevScrollTop !== null && mainStage) {
      mainStage.scrollTop = prevScrollTop;
    }
    updateActiveRailDateOnScroll();
  }

  /* ==========================================================================
     本地 SVG 图表 1：总览柱状图（固定高度，不突破外层范围）
     ========================================================================== */

  function buildBarChartSvg(view, bv) {
    const buckets = view.bucketTotals;
    const width = 520;
    const height = 184;
    const padLeft = 48;
    const padRight = 14;
    const padTop = 16;
    const padBottom = 30;
    const plotW = width - padLeft - padRight;
    const plotH = height - padTop - padBottom;

    let maxVal = 0;
    for (const bt of buckets) {
      if (bt.expenseCent > maxVal) maxVal = bt.expenseCent;
      if (bt.incomeCent > maxVal) maxVal = bt.incomeCent;
    }
    if (maxVal === 0) maxVal = 10000;

    const groupW = plotW / Math.max(1, buckets.length);
    const barW = Math.min(18, Math.max(7, Math.floor(groupW * 0.28)));
    const gap = 4;

    const gridLines = [0, 0.5, 1].map((ratio) => {
      const y = Math.round(padTop + plotH * (1 - ratio));
      const labelVal = Math.round((maxVal * ratio) / 100);
      return `
        <line x1="${padLeft}" y1="${y}" x2="${width - padRight}" y2="${y}" stroke="#EAEAEF" stroke-dasharray="${ratio === 0 ? 'none' : '3 3'}" />
        <text x="${padLeft - 6}" y="${y + 4}" text-anchor="end" font-size="10.5" fill="#86868B">¥${labelVal}</text>
      `;
    }).join('');

    const barGroups = buckets.map((bt, idx) => {
      const cx = padLeft + idx * groupW + groupW / 2;
      const expH = bt.expenseCent > 0 ? Math.max(4, Math.round((bt.expenseCent / maxVal) * plotH)) : 0;
      const incH = bt.incomeCent > 0 ? Math.max(4, Math.round((bt.incomeCent / maxVal) * plotH)) : 0;

      const expX = Math.round(cx - barW - gap / 2);
      const expY = padTop + plotH - expH;
      const incX = Math.round(cx + gap / 2);
      const incY = padTop + plotH - incH;

      const isBarSelected = bv.selection.kind === 'BAR' && bv.selection.bucketKey === bt.bucket.key;
      const hasAnyBarSel = bv.selection.kind === 'BAR';

      const expDayRatioH = Math.round(expH * (bt.dayHighlightExpenseRatio || 0));
      const incDayRatioH = Math.round(incH * (bt.dayHighlightIncomeRatio || 0));
      const isDayInThisBucket = bv.selection.kind === 'DAY' && bv.selection.date >= bt.bucket.start && bv.selection.date <= bt.bucket.endInclusive;

      const baseOpacity = hasAnyBarSel && !isBarSelected ? 0.35 : (bv.selection.kind === 'DAY' && !isDayInThisBucket ? 0.38 : 0.88);
      // 与收/支/总唯一类型状态同步：仅看支出时淡化收入柱，仅看收入时淡化支出柱
      const expOpacity = view.derivedMetric === 'INCOME' ? 0.2 : baseOpacity;
      const incOpacity = view.derivedMetric === 'EXPENSE' ? 0.2 : baseOpacity;

      return `
        <g class="bar-bucket-group">
          ${isBarSelected || isDayInThisBucket ? `
            <rect x="${Math.round(cx - groupW * 0.42)}" y="${padTop}" width="${Math.round(groupW * 0.84)}" height="${plotH}" rx="7" fill="rgba(0,113,227,0.06)" />
          ` : ''}

          <!-- 支出柱 -->
          <g
            class="svg-bar-hit"
            role="button"
            tabindex="0"
            aria-label="${bt.bucket.fullLabel} 支出 ${Domain.formatYuan(bt.expenseCent)}（点击筛选支出）"
            data-bar-type="EXPENSE"
            data-bar-key="${bt.bucket.key}"
            data-bar-start="${bt.bucket.start}"
            data-bar-end="${bt.bucket.endInclusive}"
            data-tip="${Domain.escapeHtml(`${bt.bucket.fullLabel} · 支出 ${Domain.formatYuan(bt.expenseCent)}${isDayInThisBucket && bt.expenseCent > 0 ? `（当日占 ${Math.round(bt.dayHighlightExpenseRatio * 100)}%）` : ''}`)}"
            style="cursor:pointer;"
          >
            <rect x="${expX - 2}" y="${padTop}" width="${barW + 4}" height="${plotH}" fill="transparent" />
            ${expH > 0 ? `
              <rect x="${expX}" y="${expY}" width="${barW}" height="${expH}" rx="4" fill="${bv.selection.kind === 'DAY' && isDayInThisBucket ? '#F2B8B2' : '#D15B52'}" opacity="${expOpacity}" />
              ${bv.selection.kind === 'DAY' && isDayInThisBucket && expDayRatioH > 0 ? `
                <rect x="${expX}" y="${padTop + plotH - expDayRatioH}" width="${barW}" height="${expDayRatioH}" rx="3" fill="#0071E3" />
              ` : ''}
            ` : `<rect x="${expX}" y="${padTop + plotH - 2}" width="${barW}" height="2" rx="1" fill="#E5E5EA" />`}
          </g>

          <!-- 收入柱 -->
          <g
            class="svg-bar-hit"
            role="button"
            tabindex="0"
            aria-label="${bt.bucket.fullLabel} 收入 ${Domain.formatYuan(bt.incomeCent)}（点击筛选收入）"
            data-bar-type="INCOME"
            data-bar-key="${bt.bucket.key}"
            data-bar-start="${bt.bucket.start}"
            data-bar-end="${bt.bucket.endInclusive}"
            data-tip="${Domain.escapeHtml(`${bt.bucket.fullLabel} · 收入 ${Domain.formatYuan(bt.incomeCent)}${isDayInThisBucket && bt.incomeCent > 0 ? `（当日占 ${Math.round(bt.dayHighlightIncomeRatio * 100)}%）` : ''}`)}"
            style="cursor:pointer;"
          >
            <rect x="${incX - 2}" y="${padTop}" width="${barW + 4}" height="${plotH}" fill="transparent" />
            ${incH > 0 ? `
              <rect x="${incX}" y="${incY}" width="${barW}" height="${incH}" rx="4" fill="${bv.selection.kind === 'DAY' && isDayInThisBucket ? '#AEDEC4' : '#248A5B'}" opacity="${incOpacity}" />
              ${bv.selection.kind === 'DAY' && isDayInThisBucket && incDayRatioH > 0 ? `
                <rect x="${incX}" y="${padTop + plotH - incDayRatioH}" width="${barW}" height="${incDayRatioH}" rx="3" fill="#0071E3" />
              ` : ''}
            ` : `<rect x="${incX}" y="${padTop + plotH - 2}" width="${barW}" height="2" rx="1" fill="#E5E5EA" />`}
          </g>

          <text x="${Math.round(cx)}" y="${height - 8}" text-anchor="middle" font-size="10.5" fill="${(isBarSelected || isDayInThisBucket) ? '#0071E3' : '#6E6E73'}" font-weight="${(isBarSelected || isDayInThisBucket) ? '600' : '400'}">
            ${Domain.escapeHtml(bt.bucket.label)}
          </text>
        </g>
      `;
    }).join('');

    return `
      <svg viewBox="0 0 ${width} ${height}" width="100%" height="${height}" role="img" aria-label="周期收支柱状图">
        ${gridLines}
        ${barGroups}
      </svg>
    `;
  }

  /* ==========================================================================
     本地 SVG 图表 2：每日消费热力点阵（严格切割在外层时间范围内，同步子范围高亮）
     ========================================================================== */

  function buildAnnualHeatmapSvg(view, bv) {
    const year = view.anchorYear;
    const metric = view.derivedMetric;
    const cellSize = 9.5;
    const cellGap = 2.5;
    const step = cellSize + cellGap;
    const padLeft = 26;
    const padTop = 24;

    const jan1 = `${year}-01-01`;
    const dec31 = `${year}-12-31`;
    const jan1Dow = new Date(year, 0, 1).getDay();
    const isoOffset = (jan1Dow === 0 ? 7 : jan1Dow) - 1;

    const weeks = [];
    let curDate = jan1;
    let col = 0;
    let row = isoOffset;
    const monthLabels = [];
    let lastLabeledMonth = 0;

    while (curDate <= dec31) {
      if (!weeks[col]) weeks[col] = Array(7).fill(null);
      weeks[col][row] = curDate;

      const mNum = Number(curDate.slice(5, 7));
      if (mNum !== lastLabeledMonth && row <= 2) {
        monthLabels.push({ month: mNum, x: padLeft + col * step });
        lastLabeledMonth = mNum;
      }

      row++;
      if (row >= 7) {
        row = 0;
        col++;
      }
      curDate = Domain.addDays(curDate, 1);
    }

    const totalCols = weeks.length;
    const svgW = Math.max(660, Math.ceil(padLeft + totalCols * step + 8));
    const svgH = 160;
    const maxM = view.maxDailyMetricCent;

    const outerStart = view.effectiveOuter.start;
    const outerEnd = view.effectiveOuter.end;
    const rangeStart = view.activeRange.start;
    const rangeEnd = view.activeRange.end;

    function getCellFill(ymd, outOfOuter) {
      if (outOfOuter) return '#F4F4F6';
      const entry = view.dailyMap.get(ymd);
      if (!entry || (entry.incomeCent <= 0 && entry.expenseCent <= 0)) {
        return '#EAECEF';
      }

      if (metric === 'TOTAL') {
        const net = entry.incomeCent - entry.expenseCent;
        if (net > 0) {
          const denom = view.maxDailyNetIncomeCent || net;
          const ratio = net / denom;
          if (ratio <= 0.25) return '#CBEBD9';
          if (ratio <= 0.50) return '#8ED4AE';
          if (ratio <= 0.75) return '#4FB57F';
          return '#248A5B';
        }
        if (net < 0) {
          const absNet = -net;
          const denom = view.maxDailyNetExpenseCent || absNet;
          const ratio = absNet / denom;
          if (ratio <= 0.25) return '#FAD9D6';
          if (ratio <= 0.50) return '#F0ACA5';
          if (ratio <= 0.75) return '#E27E74';
          return '#D15B52';
        }
        return '#7F8EA8'; // 收支相抵持平：专属石板蓝灰，区别于“无记录”
      }

      const val = metric === 'INCOME' ? entry.incomeCent : entry.expenseCent;
      if (val <= 0 || maxM <= 0) return '#EAECEF';
      const ratio = val / maxM;
      if (metric === 'INCOME') {
        if (ratio <= 0.25) return '#CBEBD9';
        if (ratio <= 0.50) return '#8ED4AE';
        if (ratio <= 0.75) return '#4FB57F';
        return '#248A5B';
      }
      if (ratio <= 0.25) return '#FAD9D6';
      if (ratio <= 0.50) return '#F0ACA5';
      if (ratio <= 0.75) return '#E27E74';
      return '#D15B52';
    }

    const cellsSvg = [];
    weeks.forEach((colArr, cIdx) => {
      colArr.forEach((ymd, rIdx) => {
        if (!ymd) return;
        const x = padLeft + cIdx * step;
        const y = padTop + rIdx * step;
        const outOfOuter = ymd < outerStart || ymd > outerEnd || ymd > DEMO_TODAY;
        const fill = getCellFill(ymd, outOfOuter);
        const inActiveRange = !outOfOuter && ymd >= rangeStart && ymd <= rangeEnd;
        const isSingleDaySelected = bv.selection.kind === 'DAY' && bv.selection.date === ymd;

        const entry = view.dailyMap.get(ymd) || { incomeCent: 0, expenseCent: 0 };
        const hasActivity = entry.incomeCent > 0 || entry.expenseCent > 0;
        const netCent = entry.incomeCent - entry.expenseCent;
        const netText = !hasActivity
          ? '无收支记录'
          : netCent > 0
            ? `净收入 +${Domain.formatYuan(netCent)}`
            : netCent < 0
              ? `净支出 -${Domain.formatYuan(Math.abs(netCent))}`
              : '收支相抵 ¥0.00';
        const tip = metric === 'TOTAL'
          ? (hasActivity
              ? `${ymd} · ${netText}（收入 ${Domain.formatYuan(entry.incomeCent)} · 支出 ${Domain.formatYuan(entry.expenseCent)}）`
              : `${ymd} · 无收支记录`)
          : `${ymd} · 支出 ${Domain.formatYuan(entry.expenseCent)} · 收入 ${Domain.formatYuan(entry.incomeCent)}`;

        cellsSvg.push(`
          <rect
            x="${x}"
            y="${y}"
            width="${cellSize}"
            height="${cellSize}"
            rx="2.3"
            fill="${fill}"
            stroke="${isSingleDaySelected ? '#0071E3' : (inActiveRange ? 'rgba(0,113,227,0.38)' : 'none')}"
            stroke-width="${isSingleDaySelected ? '2' : (inActiveRange ? '1' : '0')}"
            opacity="${outOfOuter ? '0.32' : (inActiveRange ? '1' : '0.68')}"
            ${outOfOuter ? '' : `class="svg-heat-day" role="button" tabindex="0" data-heat-date="${ymd}" data-tip="${Domain.escapeHtml(tip)}" style="cursor:pointer;"`}
          />
        `);
      });
    });

    const legendSvg = metric === 'TOTAL'
      ? `
        <g transform="translate(${svgW - 262}, ${svgH - 17})" aria-label="总模式双色净收支图例">
          <rect x="0" y="0" width="9" height="9" rx="2" fill="#EAECEF" />
          <text x="12" y="8.5" font-size="9.5" fill="#86868B">无记录</text>
          <text x="50" y="8.5" font-size="10" fill="#D15B52" font-weight="500">净支出</text>
          <rect x="84" y="0" width="9" height="9" rx="2" fill="#D15B52" />
          <rect x="95" y="0" width="9" height="9" rx="2" fill="#E27E74" />
          <rect x="106" y="0" width="9" height="9" rx="2" fill="#F0ACA5" />
          <rect x="117" y="0" width="9" height="9" rx="2" fill="#FAD9D6" />
          <rect x="131" y="0" width="9" height="9" rx="2" fill="#7F8EA8" />
          <text x="143" y="8.5" font-size="9.5" fill="#5F6B80" font-weight="500">持平</text>
          <rect x="169" y="0" width="9" height="9" rx="2" fill="#CBEBD9" />
          <rect x="180" y="0" width="9" height="9" rx="2" fill="#8ED4AE" />
          <rect x="191" y="0" width="9" height="9" rx="2" fill="#4FB57F" />
          <rect x="202" y="0" width="9" height="9" rx="2" fill="#248A5B" />
          <text x="215" y="8.5" font-size="10" fill="#248A5B" font-weight="500">净收入</text>
        </g>
      `
      : `
        <g transform="translate(${svgW - 166}, ${svgH - 17})" aria-label="${metric === 'INCOME' ? '收入' : '支出'}强度图例">
          <text x="0" y="8.5" font-size="10" fill="#86868B">${metric === 'INCOME' ? '收入低' : '支出低'}</text>
          <rect x="34" y="0" width="9" height="9" rx="2" fill="#EAECEF" />
          <rect x="46" y="0" width="9" height="9" rx="2" fill="${metric === 'INCOME' ? '#CBEBD9' : '#FAD9D6'}" />
          <rect x="58" y="0" width="9" height="9" rx="2" fill="${metric === 'INCOME' ? '#8ED4AE' : '#F0ACA5'}" />
          <rect x="70" y="0" width="9" height="9" rx="2" fill="${metric === 'INCOME' ? '#4FB57F' : '#E27E74'}" />
          <rect x="82" y="0" width="9" height="9" rx="2" fill="${metric === 'INCOME' ? '#248A5B' : '#D15B52'}" />
          <text x="96" y="8.5" font-size="10" fill="#86868B">${metric === 'INCOME' ? '收入高' : '支出高'}</text>
        </g>
      `;

    return `
      <svg viewBox="0 0 ${svgW} ${svgH}" width="100%" height="${svgH}" role="img" aria-label="${year}年每日消费热力点阵">
        ${monthLabels.map((ml) => `<text x="${ml.x}" y="15" font-size="10" fill="#86868B">${ml.month}月</text>`).join('')}
        <text x="2" y="${padTop + 8}" font-size="9.5" fill="#86868B">一</text>
        <text x="2" y="${padTop + step * 2 + 8}" font-size="9.5" fill="#86868B">三</text>
        <text x="2" y="${padTop + step * 4 + 8}" font-size="9.5" fill="#86868B">五</text>
        <text x="2" y="${padTop + step * 6 + 8}" font-size="9.5" fill="#86868B">日</text>
        ${cellsSvg.join('')}
        ${legendSvg}
      </svg>
    `;
  }

  /* ==========================================================================
     日期分组列表 / 金额排序普通列表 / 空状态区分 / 页面级无背景日期导航轨
     ========================================================================== */

  function renderBillsListSection(view) {
    if (view.listBills.length === 0) {
      if (view.rawPeriodCount === 0 && !view.hasAnyActiveFilter && !view.effectiveOuter.isCustom) {
        return `
          <div class="empty-state-card">
            <div class="empty-meteor-art">${icon('plusCircle')}</div>
            <h2 class="empty-title">当前周期还没有账单</h2>
            <p class="empty-desc">本周期内暂无收支记录，记录第一笔日常开销或收入后即可在此查看图表与分组明细。</p>
            <button type="button" class="btn btn-primary" id="btnEmptyGoEntry">记一笔</button>
          </div>
        `;
      }
      return `
        <div class="empty-state-card">
          <div class="empty-meteor-art">${icon('search')}</div>
          <h2 class="empty-title">没有符合筛选的账单</h2>
          <p class="empty-desc">当前时间范围、类型、分类、标签或搜索词组合下没有匹配记录，不会自动清空您的筛选条件。</p>
          <div style="display:flex;gap:8px;">
            ${view.hasAnyActiveFilter ? `<button type="button" class="btn btn-soft" id="btnEmptyClearFilters">清除筛选</button>` : ''}
            ${view.effectiveOuter.isCustom ? `<button type="button" class="btn" id="btnEmptyClearOuter">重置全范围</button>` : ''}
          </div>
        </div>
      `;
    }

    if (view.flatMode) {
      return `
        <div class="date-group-card">
          <div class="date-group-header">
            <span class="date-group-title">按金额排序明细列表</span>
            <span class="date-group-count">共 ${view.listBills.length} 笔</span>
          </div>
          ${view.listBills.map((bill) => renderSingleBillRow(bill, view, true)).join('')}
        </div>
      `;
    }

    return `
      <div class="bills-list-column">
        ${view.dateGroups.map((group) => `
          <section
            class="date-group-card ${flashDateGroup === group.date ? 'flash-highlight' : ''}"
            id="date-group-${group.date}"
            data-group-date="${group.date}"
          >
            <div class="date-group-header">
              <div>
                <span class="date-group-title">${group.chineseDate}</span>
                ${group.relativeLabel ? `<span class="date-group-rel">· ${group.relativeLabel}</span>` : ''}
              </div>
              <span class="date-group-count">${group.bills.length} 笔</span>
            </div>
            <div>
              ${group.bills.map((bill) => renderSingleBillRow(bill, view, false)).join('')}
            </div>
          </section>
        `).join('')}
      </div>
    `;
  }

  function renderPageLevelDateRail(view) {
    const railRoot = document.getElementById('pageDateRailRoot');
    if (!railRoot) return;

    if (view.flatMode || view.dateGroups.length === 0) {
      railRoot.innerHTML = '';
      hideRailTooltip();
      return;
    }

    if (!activeRailDate || !view.dateGroups.some((g) => g.date === activeRailDate)) {
      activeRailDate = view.dateGroups[0].date;
    }

    let lastRailMonthKey = '';
    const railItemsHtml = view.dateGroups.map((g, idx) => {
      const mKey = `${g.year}-${g.month}`;
      let divider = '';
      if (mKey !== lastRailMonthKey) {
        lastRailMonthKey = mKey;
        divider = `<div class="rail-month-divider">${g.month}月</div>`;
      }
      const isCur = activeRailDate === g.date;
      return `
        ${divider}
        <button
          type="button"
          class="rail-date-tick-btn ${isCur ? 'active' : ''}"
          data-rail-idx="${idx}"
          data-rail-date="${g.date}"
          data-rail-count="${g.bills.length}"
          data-rail-exp="${g.expenseCent}"
          aria-label="滚动定位到 ${g.chineseDate}（${g.bills.length} 笔）"
        >
          <span class="rail-tick-line"></span>
        </button>
      `;
    }).join('');

    railRoot.innerHTML = `
      <nav class="date-nav-rail" id="dateNavRail" aria-label="页面级日期导航轨">
        ${railItemsHtml}
      </nav>
    `;

    bindDateNavRailEvents(railRoot);
  }

  function renderSingleBillRow(bill, view, includeDateInTimeCol) {
    const cat = view.categoryMap.get(bill.categoryId);
    const timeDisp = Domain.getBillTimeDisplay(bill);
    const dateStr = Domain.getBillDateStr(bill);
    const payLabel = Domain.getPaymentLabel(bill.paymentMethod, PAYMENT_METHODS);
    const isUnrecorded = timeDisp === '未记录时间';

    const leftTimeLabel = includeDateInTimeCol
      ? `${dateStr.slice(5)} ${isUnrecorded ? '未记录' : timeDisp}`
      : timeDisp;

    return `
      <div class="bill-list-row ${flashBillId === bill.id ? 'flash-highlight' : ''}" id="bill-row-${bill.id}" data-bill-row="${bill.id}">
        <div class="bill-time-cell ${isUnrecorded ? 'unrecorded' : ''}">${Domain.escapeHtml(leftTimeLabel)}</div>

        <div class="bill-purpose-cell">
          <div class="bill-purpose-main" title="${Domain.escapeHtml(bill.merchantOrPurpose)}">${Domain.escapeHtml(bill.merchantOrPurpose)}</div>
          ${bill.note ? `<div class="bill-note-sub" title="${Domain.escapeHtml(bill.note)}">${Domain.escapeHtml(bill.note)}</div>` : ''}
        </div>

        <div class="bill-cat-cell">
          <span class="cat-card-icon" style="width:24px;height:24px;background:${(cat?.colorHex || '#777777')}18;color:${cat?.colorHex || '#777777'};">
            ${icon(cat?.iconKey || 'inbox')}
          </span>
          <span>${Domain.escapeHtml(cat?.name || '未分类')}${cat && !cat.enabled ? ' (停用)' : ''}</span>
        </div>

        <div class="bill-tags-cell">
          ${(bill.tagIds && bill.tagIds.length > 0)
            ? bill.tagIds.map((tid) => {
                const t = view.tagMap.get(tid);
                return t ? `<span class="mini-tag-chip">${Domain.escapeHtml(t.name)}</span>` : '';
              }).join('')
            : '<span style="color:var(--text-placeholder);font-size:12px;">—</span>'}
        </div>

        <div class="bill-pay-cell">${Domain.escapeHtml(payLabel)}</div>

        <div class="bill-amount-cell ${bill.type === 'INCOME' ? 'income' : 'expense'}">
          ${Domain.formatSignedBillAmount(bill.amountCent, bill.type)}
        </div>

        <div class="bill-actions-cell">
          <button type="button" class="icon-btn" data-edit-bill="${bill.id}" title="编辑账单" aria-label="编辑账单 ${Domain.escapeHtml(bill.merchantOrPurpose)}">${icon('edit')}</button>
          <button type="button" class="icon-btn" style="color:var(--expense);" data-del-bill="${bill.id}" title="删除账单" aria-label="删除账单 ${Domain.escapeHtml(bill.merchantOrPurpose)}">${icon('trash')}</button>
        </div>
      </div>
    `;
  }

  /* ==========================================================================
     绑定外层范围、双图表联动、类型状态同步、筛选浮层与页面级日期导航轨事件
     ========================================================================== */

  function bindBillsPageEvents(view) {
    const app = window.StarFlow.App;
    const pageEl = document.getElementById('pageBills');
    const bv = app.state.billsView;

    // 1. 打开一体化双日历修改外层时间范围
    const dualRangeBtn = pageEl.querySelector('#btnOpenDualRange');
    dualRangeBtn.onclick = () => {
      Components.openDualRangeCalendarModal({
        initialRange: bv.outerRange ? { ...bv.outerRange } : null,
        triggerEl: dualRangeBtn,
        onApply(appliedRange) {
          bv.outerRange = appliedRange;
          bv.granularityOverride = null; // 外层范围变化时默认自动选择粒度
          bv.selection = { kind: 'NONE' };
          bv.anchorDate = appliedRange ? appliedRange.end : DEMO_TODAY;
          renderBillsPage(false);
        }
      });
    };

    const clearOuterBtn = pageEl.querySelector('#btnClearOuterRange');
    if (clearOuterBtn) {
      clearOuterBtn.onclick = () => {
        bv.outerRange = null;
        bv.granularityOverride = null;
        bv.selection = { kind: 'NONE' };
        bv.anchorDate = DEMO_TODAY;
        renderBillsPage(false);
      };
    }

    // 2. 图表 1：粒度切换与“自动”恢复按钮
    const autoBtn = pageEl.querySelector('#btnAutoGranularity');
    if (autoBtn) {
      autoBtn.onclick = () => {
        if (!bv.granularityOverride) return;
        bv.granularityOverride = null;
        bv.selection = { kind: 'NONE' };
        renderBillsPage(true);
      };
    }

    pageEl.querySelectorAll('#billsModeSeg .seg-btn').forEach((btn) => {
      btn.onclick = () => {
        if (view.singleDayForced) return;
        const chosen = btn.dataset.viewMode;
        bv.granularityOverride = chosen;
        bv.selection = { kind: 'NONE' };
        renderBillsPage(true);
      };
    });

    // 3. 图表 1 底部周期导航：‹ 2026-11 › 同时驱动图表 1、图表 2 和列表
    pageEl.querySelector('#btnPeriodPrev').onclick = () => {
      if (!view.periodInfo.canStepPrev) return;
      stepPeriod(-1, view);
    };
    pageEl.querySelector('#btnPeriodNext').onclick = () => {
      if (!view.periodInfo.canStepNext) return;
      stepPeriod(1, view);
    };

    const clearChartBtn = pageEl.querySelector('#btnClearChartSel');
    if (clearChartBtn) {
      clearChartBtn.onclick = () => {
        bv.selection = { kind: 'NONE' };
        renderBillsPage(true);
      };
    }

    // 4. 柱状图点击与悬停
    pageEl.querySelectorAll('.svg-bar-hit').forEach((g) => {
      const triggerBar = () => {
        hideChartTooltip();
        const key = g.dataset.barKey;
        const start = g.dataset.barStart;
        const end = g.dataset.barEnd;
        const barType = g.dataset.barType; // 'EXPENSE' | 'INCOME'

        const sameBar = bv.selection.kind === 'BAR' && bv.selection.bucketKey === key;
        const sameType = bv.query.types.length === 1 && bv.query.types[0] === barType;

        if (sameBar && sameType) {
          // 再次点击同一根柱：取消区间选中并恢复“总”
          bv.selection = { kind: 'NONE' };
          bv.query.types = [];
        } else {
          // 点击支出柱 / 收入柱：选中区间，并同步切换唯一类型状态（图表 2 收/支/总 与公共筛选立即联动）
          bv.selection = { kind: 'BAR', bucketKey: key, start, end };
          bv.query.types = [barType];
        }
        renderBillsPage(true);
      };

      g.addEventListener('click', triggerBar);
      g.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          triggerBar();
        }
      });
      g.addEventListener('mouseenter', (e) => showSvgTip(e, g.dataset.tip));
      g.addEventListener('mousemove', (e) => showSvgTip(e, g.dataset.tip));
      g.addEventListener('mouseleave', hideChartTooltip);
    });

    // 5. 热力点阵某日点击与悬停（仅允许外层范围内日期，点击移动周期锚点并更新子范围）
    pageEl.querySelectorAll('.svg-heat-day').forEach((rect) => {
      const triggerDay = () => {
        hideChartTooltip();
        const clickedDate = rect.dataset.heatDate;
        if (bv.selection.kind === 'DAY' && bv.selection.date === clickedDate) {
          bv.selection = { kind: 'NONE' };
        } else {
          bv.anchorDate = clickedDate;
          bv.selection = { kind: 'DAY', date: clickedDate };
        }
        renderBillsPage(true);
      };

      rect.addEventListener('click', triggerDay);
      rect.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          triggerDay();
        }
      });
      rect.addEventListener('mouseenter', (e) => showSvgTip(e, rect.dataset.tip));
      rect.addEventListener('mousemove', (e) => showSvgTip(e, rect.dataset.tip));
      rect.addEventListener('mouseleave', hideChartTooltip);
    });

    // 6. 图表 2 右上角 收 / 支 / 总 切换 —— 直接修改公共筛选 query.types 唯一状态
    pageEl.querySelectorAll('#heatmapMetricSeg .seg-btn').forEach((btn) => {
      btn.onclick = () => {
        const m = btn.dataset.calMetric;
        if (m === 'INCOME') {
          bv.query.types = ['INCOME'];
        } else if (m === 'EXPENSE') {
          bv.query.types = ['EXPENSE'];
        } else {
          bv.query.types = [];
        }
        renderBillsPage(true);
      };
    });

    // 7. 公共筛选类型多选 —— 与图表 2 收 / 支 / 总 共享同一 query.types 状态
    pageEl.querySelectorAll('[data-filter-type]').forEach((btn) => {
      btn.onclick = () => {
        const t = btn.dataset.filterType;
        if (bv.query.types.includes(t)) {
          bv.query.types = bv.query.types.filter((x) => x !== t);
        } else {
          bv.query.types.push(t);
        }
        renderBillsPage(true);
      };
    });

    // 8. 公共筛选：分类多选与标签多选（严格复用同一组件且无创建入口）
    const filterCatBtn = pageEl.querySelector('#btnFilterCatPopover');
    filterCatBtn.onclick = () => openFilterCategoryPopover(filterCatBtn);

    const filterTagBtn = pageEl.querySelector('#btnFilterTagPopover');
    filterTagBtn.onclick = () => openFilterTagPopover(filterTagBtn);

    const clearBatchBtn = pageEl.querySelector('#btnClearBatchFilter');
    if (clearBatchBtn) {
      clearBatchBtn.onclick = () => {
        bv.query.importBatchId = null;
        renderBillsPage(false);
      };
    }

    // 9. 关键词搜索
    const kwInput = pageEl.querySelector('#billsKeywordInput');
    let kwComposing = false;
    kwInput.addEventListener('compositionstart', () => { kwComposing = true; });
    kwInput.addEventListener('compositionend', () => {
      kwComposing = false;
      applyKeyword(kwInput);
    });
    kwInput.addEventListener('input', (e) => {
      if (kwComposing || e.isComposing) return;
      applyKeyword(kwInput);
    });

    // 10. “清除筛选”只清理公共筛选与图表子选中，不清空最外层时间范围（规格 10.7）
    const clearPublicFn = () => {
      bv.selection = { kind: 'NONE' };
      bv.query = {
        types: [],
        categoryIds: [],
        tagIds: [],
        keyword: '',
        importBatchId: null
      };
      outOfFilterEditedBill = null;
      renderBillsPage(false);
    };

    pageEl.querySelector('#btnClearPublicFilters')?.addEventListener('click', clearPublicFn);
    pageEl.querySelector('#btnEmptyClearFilters')?.addEventListener('click', clearPublicFn);
    pageEl.querySelector('#btnEmptyClearOuter')?.addEventListener('click', () => {
      bv.outerRange = null;
      bv.granularityOverride = null;
      bv.selection = { kind: 'NONE' };
      renderBillsPage(false);
    });
    pageEl.querySelector('#btnEmptyGoEntry')?.addEventListener('click', () => app.navigateTo('ENTRY'));

    pageEl.querySelector('#btnLocateHiddenBill')?.addEventListener('click', () => {
      const targetId = outOfFilterEditedBill?.id;
      const targetBill = app.state.data.bills.find((b) => b.id === targetId);
      outOfFilterEditedBill = null;
      if (targetBill) {
        clearPublicFn();
        bv.outerRange = null;
        bv.granularityOverride = null;
        bv.anchorDate = Domain.getBillDateStr(targetBill);
        highlightAndScrollToBill(targetBill.id);
      }
    });
    pageEl.querySelector('#btnClearForHiddenBill')?.addEventListener('click', clearPublicFn);
    pageEl.querySelector('#btnDismissHiddenNotice')?.addEventListener('click', () => {
      outOfFilterEditedBill = null;
      renderBillsPage(true);
    });

    // 11. 排序切换
    pageEl.querySelector('#billsSortSelect').onchange = (e) => {
      bv.sortKey = e.target.value;
      renderBillsPage(false);
    };

    // 12. 编辑与删除账单
    pageEl.querySelectorAll('[data-edit-bill]').forEach((btn) => {
      btn.onclick = () => openEditBillModal(btn.dataset.editBill, btn);
    });
    pageEl.querySelectorAll('[data-del-bill]').forEach((btn) => {
      btn.onclick = () => openDeleteBillConfirm(btn.dataset.delBill, btn);
    });
  }

  function applyKeyword(kwInput) {
    const app = window.StarFlow.App;
    const val = kwInput.value;
    const caret = kwInput.selectionStart;
    app.state.billsView.query.keyword = val;
    app.state.billsView.selection = { kind: 'NONE' };
    renderBillsPage(false);
    const nextInput = document.getElementById('billsKeywordInput');
    if (nextInput) {
      nextInput.focus();
      if (typeof caret === 'number') nextInput.setSelectionRange(caret, caret);
    }
  }

  function stepPeriod(dir, view) {
    const app = window.StarFlow.App;
    const bv = app.state.billsView;
    const mode = view.effectiveMode;
    const p = Domain.parseYmd(view.clampedAnchor) || Domain.parseYmd(DEMO_TODAY);
    let nextDate = view.clampedAnchor;

    if (mode === 'YEAR') {
      const ny = p.y + dir;
      nextDate = `${ny}-${String(p.m).padStart(2, '0')}-${String(Math.min(p.d, Domain.daysInMonth(ny, p.m))).padStart(2, '0')}`;
    } else if (mode === 'MONTH') {
      const nm = Domain.addMonths({ year: p.y, month: p.m }, dir);
      const day = Math.min(p.d, Domain.daysInMonth(nm.year, nm.month));
      nextDate = `${nm.year}-${String(nm.month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
    } else if (mode === 'WEEK') {
      nextDate = Domain.addDays(view.clampedAnchor, dir * 7);
    } else {
      nextDate = Domain.addDays(view.clampedAnchor, dir);
    }

    if (nextDate < view.effectiveOuter.start) nextDate = view.effectiveOuter.start;
    if (nextDate > view.effectiveOuter.end) nextDate = view.effectiveOuter.end;

    bv.anchorDate = nextDate;
    bv.selection = { kind: 'NONE' };
    renderBillsPage(true);
  }

  function showSvgTip(e, text) {
    if (!text) return;
    const tip = ensureChartTooltip();
    tip.textContent = text;
    tip.classList.remove('hidden');
    const x = Math.min(window.innerWidth - tip.offsetWidth - 14, e.clientX + 12);
    const y = Math.max(12, e.clientY - 36);
    tip.style.left = `${x}px`;
    tip.style.top = `${y}px`;
  }

  function openFilterCategoryPopover(anchorBtn) {
    Components.closePopover(false);
    const app = window.StarFlow.App;
    const bv = app.state.billsView;
    const root = document.getElementById('popoverRoot');

    const pop = document.createElement('div');
    pop.className = 'floating-popover';
    pop.style.width = '380px';
    root.appendChild(pop);

    pop.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px;">
        <span style="font-size:13px;font-weight:600;">按分类筛选（可多选，无创建）</span>
        <button type="button" class="link-btn" id="btnResetCatFilter">清空已选</button>
      </div>
      <div id="filterCatMount"></div>
    `;

    const rect = anchorBtn.getBoundingClientRect();
    pop.style.left = `${Math.min(window.innerWidth - 396, Math.max(16, rect.left))}px`;
    pop.style.top = `${rect.bottom + 6}px`;

    const selInst = Components.mountCategorySelector(pop.querySelector('#filterCatMount'), {
      getBillType: () => {
        const types = app.state.billsView.query.types;
        return types.length === 1 ? types[0] : 'ALL';
      },
      multiple: true,
      allowCreate: false,
      initialSelectedIds: bv.query.categoryIds,
      onChange(nextIds) {
        bv.query.categoryIds = nextIds;
        bv.selection = { kind: 'NONE' };
        renderBillsPage(true);
      }
    });

    pop.querySelector('#btnResetCatFilter').onclick = () => {
      bv.query.categoryIds = [];
      selInst.setSelected([]);
      renderBillsPage(true);
    };

    const onDown = (e) => {
      if (!pop.contains(e.target) && !anchorBtn.contains(e.target)) {
        selInst.destroy();
        root.innerHTML = '';
        document.removeEventListener('mousedown', onDown);
      }
    };
    setTimeout(() => document.addEventListener('mousedown', onDown), 0);
  }

  function openFilterTagPopover(anchorBtn) {
    Components.closePopover(false);
    const app = window.StarFlow.App;
    const bv = app.state.billsView;
    const root = document.getElementById('popoverRoot');

    const pop = document.createElement('div');
    pop.className = 'floating-popover';
    pop.style.width = '360px';
    root.appendChild(pop);

    pop.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px;">
        <span style="font-size:13px;font-weight:600;">按标签筛选（任一命中 OR）</span>
        <button type="button" class="link-btn" id="btnResetTagFilter">清空已选</button>
      </div>
      <div id="filterTagMount"></div>
    `;

    const rect = anchorBtn.getBoundingClientRect();
    pop.style.left = `${Math.min(window.innerWidth - 376, Math.max(16, rect.left))}px`;
    pop.style.top = `${rect.bottom + 6}px`;

    const tagInst = Components.mountTagInput(pop.querySelector('#filterTagMount'), {
      initialTagIds: bv.query.tagIds,
      allowCreate: false,
      maxTags: 30,
      placeholder: '输入搜索已有标签或点击右侧展开…',
      onChange(nextIds) {
        bv.query.tagIds = nextIds;
        bv.selection = { kind: 'NONE' };
        renderBillsPage(true);
      }
    });

    pop.querySelector('#btnResetTagFilter').onclick = () => {
      bv.query.tagIds = [];
      tagInst.setSelected([]);
      renderBillsPage(true);
    };

    const onDown = (e) => {
      if (!pop.contains(e.target) && !anchorBtn.contains(e.target)) {
        tagInst.destroy();
        root.innerHTML = '';
        document.removeEventListener('mousedown', onDown);
      }
    };
    setTimeout(() => document.addEventListener('mousedown', onDown), 0);
  }

  /* ==========================================================================
     页面级日期导航轨（无背景、无边框、水波悬停、点击只滚动整页不改变筛选、高亮 2s）
     ========================================================================== */

  function bindDateNavRailEvents(railRoot) {
    const rail = railRoot.querySelector('#dateNavRail');
    if (!rail) return;
    const tickBtns = Array.from(rail.querySelectorAll('.rail-date-tick-btn'));

    const clearWaves = () => {
      if (railHoverTimer) {
        clearTimeout(railHoverTimer);
        railHoverTimer = null;
      }
      tickBtns.forEach((b) => b.classList.remove('wave-0', 'wave-1', 'wave-2'));
      hideRailTooltip();
    };

    tickBtns.forEach((btn, idx) => {
      btn.addEventListener('mouseenter', () => {
        if (railHoverTimer) clearTimeout(railHoverTimer);
        railHoverTimer = setTimeout(() => {
          tickBtns.forEach((other, j) => {
            other.classList.remove('wave-0', 'wave-1', 'wave-2');
            const dist = Math.abs(j - idx);
            if (dist === 0) other.classList.add('wave-0');
            else if (dist === 1) other.classList.add('wave-1');
            else if (dist === 2) other.classList.add('wave-2');
          });

          const tip = ensureRailTooltip();
          const dateStr = btn.dataset.railDate;
          const cnt = btn.dataset.railCount;
          const expCent = Number(btn.dataset.railExp || 0);
          tip.innerHTML = `<strong>${Domain.formatChineseDate(dateStr)}</strong> · ${cnt} 笔 · 支出 ${Domain.formatYuan(expCent)}`;
          tip.classList.remove('hidden');

          const r = btn.getBoundingClientRect();
          tip.style.left = `${Math.round(r.left - tip.offsetWidth - 10)}px`;
          tip.style.top = `${Math.round(r.top + r.height / 2 - tip.offsetHeight / 2)}px`;
        }, 45);
      });

      btn.addEventListener('click', () => {
        const targetDate = btn.dataset.railDate;
        activeRailDate = targetDate;
        tickBtns.forEach((b) => b.classList.toggle('active', b.dataset.railDate === targetDate));

        const mainStage = document.getElementById('mainStage');
        const groupEl = document.getElementById(`date-group-${targetDate}`);
        if (groupEl && mainStage) {
          const stageRect = mainStage.getBoundingClientRect();
          const groupRect = groupEl.getBoundingClientRect();
          const targetTop = Math.max(0, mainStage.scrollTop + (groupRect.top - stageRect.top) - 16);
          mainStage.scrollTo({ top: targetTop, behavior: 'smooth' });

          flashDateGroup = targetDate;
          groupEl.classList.add('flash-highlight');
          setTimeout(() => {
            if (flashDateGroup === targetDate) flashDateGroup = null;
            groupEl.classList.remove('flash-highlight');
          }, 2000);
        }
      });
    });

    rail.addEventListener('mouseleave', clearWaves);
  }

  function updateActiveRailDateOnScroll() {
    const mainStage = document.getElementById('mainStage');
    const rail = document.getElementById('dateNavRail');
    if (!mainStage || !rail) return;

    const groups = Array.from(document.querySelectorAll('.date-group-card[data-group-date]'));
    if (groups.length === 0) return;

    const stageRect = mainStage.getBoundingClientRect();
    let current = groups[0].dataset.groupDate;

    // 若已滚动至整页底部，激活最后一个可见日期组
    if (mainStage.scrollHeight - mainStage.clientHeight > 12 &&
        mainStage.scrollTop + mainStage.clientHeight >= mainStage.scrollHeight - 10) {
      current = groups[groups.length - 1].dataset.groupDate;
    } else {
      for (const g of groups) {
        const top = g.getBoundingClientRect().top - stageRect.top;
        if (top <= 140) {
          current = g.dataset.groupDate;
        } else {
          break;
        }
      }
    }

    activeRailDate = current;
    rail.querySelectorAll('.rail-date-tick-btn').forEach((btn) => {
      btn.classList.toggle('active', btn.dataset.railDate === current);
    });
  }

  document.addEventListener('DOMContentLoaded', () => {
    const mainStage = document.getElementById('mainStage');
    mainStage?.addEventListener('scroll', () => {
      if (window.StarFlow.App?.state?.route === 'BILLS') {
        updateActiveRailDateOnScroll();
      }
    });
  });

  function highlightAndScrollToBill(billId) {
    flashBillId = billId;
    renderBillsPage(false);
    requestAnimationFrame(() => {
      const rowEl = document.getElementById(`bill-row-${billId}`);
      if (rowEl) {
        rowEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
        setTimeout(() => {
          if (flashBillId === billId) flashBillId = null;
          rowEl.classList.remove('flash-highlight');
        }, 2000);
      }
    });
  }

  /* ==========================================================================
     居中编辑账单弹层（无草稿、复用分类/标签组件、收支切换轻提示、保持列表滚动位置）
     ========================================================================== */

  function openEditBillModal(billId, triggerEl) {
    const app = window.StarFlow.App;
    const bill = app.state.data.bills.find((b) => b.id === billId);
    if (!bill) return;

    const origSnapshot = {
      type: bill.type,
      amountText: Domain.centToInputString(bill.amountCent),
      purpose: bill.merchantOrPurpose,
      categoryId: bill.categoryId,
      date: Domain.getBillDateStr(bill),
      time: bill.timePrecision === 'SECOND' ? bill.occurredAt.slice(11, 16) : null,
      tagIds: [...(bill.tagIds || [])],
      paymentMethod: bill.paymentMethod || '',
      note: bill.note || ''
    };

    const draft = JSON.parse(JSON.stringify(origSnapshot));
    let editCatInst = null;
    let editTagInst = null;

    function hasUnsavedEditChanges() {
      return (
        draft.type !== origSnapshot.type ||
        draft.amountText.trim() !== origSnapshot.amountText.trim() ||
        draft.purpose !== origSnapshot.purpose ||
        draft.categoryId !== origSnapshot.categoryId ||
        draft.date !== origSnapshot.date ||
        draft.time !== origSnapshot.time ||
        draft.paymentMethod !== origSnapshot.paymentMethod ||
        draft.note !== origSnapshot.note ||
        JSON.stringify(draft.tagIds) !== JSON.stringify(origSnapshot.tagIds)
      );
    }

    function requestCloseEditModal() {
      if (!hasUnsavedEditChanges()) {
        cleanupAndClose();
        return;
      }
      Components.openStackedDialog({
        sizeClass: 'modal-sm',
        html: `
          <div class="modal-header">
            <h3 class="modal-title">放弃未保存的修改？</h3>
          </div>
          <div class="modal-body">
            当前账单存在尚未保存的编辑内容，编辑弹层不保存草稿。确定放弃本次修改吗？
          </div>
          <div class="modal-footer">
            <button type="button" class="btn" id="btnKeepEditing">继续编辑</button>
            <button type="button" class="btn btn-danger" id="btnDiscardChanges">放弃修改</button>
          </div>
        `,
        onMount(subDialog, record) {
          subDialog.querySelector('#btnKeepEditing').onclick = () => record.close(true);
          subDialog.querySelector('#btnDiscardChanges').onclick = () => {
            record.close(false);
            cleanupAndClose();
          };
        }
      });
    }

    function cleanupAndClose() {
      editCatInst?.destroy();
      editTagInst?.destroy();
      Components.closeModal(true);
    }

    Components.openModal({
      triggerEl,
      html: `<div id="editBillDialogInner" style="display:flex;flex-direction:column;max-height:calc(100vh - 64px);"></div>`,
      onRequestClose: requestCloseEditModal,
      onMount(dialog) {
        const container = dialog.querySelector('#editBillDialogInner');
        let editErrors = {};

        function renderEditForm() {
          editCatInst?.destroy();
          editTagInst?.destroy();

          container.innerHTML = `
            <div class="modal-header">
              <h3 class="modal-title">编辑账单</h3>
              <button type="button" class="icon-btn" id="btnEditCloseX" aria-label="关闭编辑弹层">${icon('close')}</button>
            </div>
            <div class="modal-body" style="display:flex;flex-direction:column;gap:14px;">
              ${editErrors.banner ? `
                <div class="inline-banner error" role="alert">
                  <span>${icon('alert')} ${Domain.escapeHtml(editErrors.banner)}</span>
                </div>
              ` : ''}

              <div style="display:flex;align-items:center;justify-content:space-between;">
                <span class="field-label">收支类型</span>
                <div class="segmented-control" id="editTypeSeg">
                  <button type="button" class="seg-btn seg-expense ${draft.type === 'EXPENSE' ? 'active' : ''}" data-etype="EXPENSE">支出</button>
                  <button type="button" class="seg-btn seg-income ${draft.type === 'INCOME' ? 'active' : ''}" data-etype="INCOME">收入</button>
                </div>
              </div>

              <div class="form-row-2col">
                <div>
                  <label class="field-label" for="editAmtInput">金额 (¥)</label>
                  <input id="editAmtInput" type="text" class="text-input num ${editErrors.amount ? 'input-error' : ''}" value="${Domain.escapeHtml(draft.amountText)}" style="margin-top:5px;font-weight:600;font-size:16px;" />
                  ${editErrors.amount ? `<div class="field-error-msg">${Domain.escapeHtml(editErrors.amount)}</div>` : ''}
                </div>
                <div>
                  <label class="field-label" for="editPurposeInput">用途</label>
                  <input id="editPurposeInput" type="text" class="text-input ${editErrors.purpose ? 'input-error' : ''}" maxlength="100" value="${Domain.escapeHtml(draft.purpose)}" style="margin-top:5px;" />
                  ${editErrors.purpose ? `<div class="field-error-msg">${Domain.escapeHtml(editErrors.purpose)}</div>` : ''}
                </div>
              </div>

              <div>
                <span class="field-label">分类</span>
                <div id="editCatMount" style="margin-top:5px;"></div>
                ${editErrors.category ? `<div class="field-error-msg">${Domain.escapeHtml(editErrors.category)}</div>` : ''}
              </div>

              <div class="form-row-2col">
                <div>
                  <span class="field-label">日期</span>
                  <button type="button" class="picker-trigger" id="editDateBtn" style="margin-top:5px;">
                    <span>${Domain.formatChineseDate(draft.date)}</span>
                    <span>${icon('calendar')}</span>
                  </button>
                </div>
                <div>
                  <span class="field-label">时间（可选）</span>
                  <button type="button" class="picker-trigger ${draft.time ? '' : 'picker-trigger-muted'}" id="editTimeBtn" style="margin-top:5px;">
                    <span>${draft.time ? draft.time : '仅日期'}</span>
                    <span>${icon('clock')}</span>
                  </button>
                </div>
              </div>

              <div>
                <span class="field-label">标签</span>
                <div id="editTagMount" style="margin-top:5px;"></div>
              </div>

              <div class="form-row-2col">
                <div>
                  <label class="field-label" for="editPaySelect">支付方式</label>
                  <select id="editPaySelect" class="select-input" style="margin-top:5px;">
                    ${PAYMENT_METHODS.map((pm) => `<option value="${pm.value}" ${draft.paymentMethod === pm.value ? 'selected' : ''}>${Domain.escapeHtml(pm.label)}</option>`).join('')}
                  </select>
                </div>
                <div>
                  <label class="field-label" for="editNoteInput">备注</label>
                  <input id="editNoteInput" type="text" class="text-input" maxlength="500" value="${Domain.escapeHtml(draft.note)}" style="margin-top:5px;" placeholder="可选备注…" />
                </div>
              </div>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn" id="btnEditCancel">取消</button>
              <button type="button" class="btn btn-primary" id="btnEditSave">保存修改</button>
            </div>
          `;

          editCatInst = Components.mountCategorySelector(container.querySelector('#editCatMount'), {
            getBillType: () => draft.type,
            multiple: false,
            allowCreate: true,
            initialSelectedIds: draft.categoryId ? [draft.categoryId] : [],
            retainedDisabledId: origSnapshot.categoryId,
            onChange(cid) {
              draft.categoryId = cid;
            }
          });

          editTagInst = Components.mountTagInput(container.querySelector('#editTagMount'), {
            initialTagIds: draft.tagIds,
            retainedDisabledIds: origSnapshot.tagIds,
            allowCreate: true,
            maxTags: 10,
            onChange(tids) {
              draft.tagIds = tids;
            }
          });

          container.querySelectorAll('#editTypeSeg .seg-btn').forEach((btn) => {
            btn.onclick = () => {
              const nt = btn.dataset.etype;
              if (nt === draft.type) return;
              draft.type = nt;
              let resetCat = false;
              if (draft.categoryId) {
                const curCat = app.state.data.categories.find((c) => c.id === draft.categoryId);
                if (!curCat || !Domain.isCategoryCompatible(curCat, nt)) {
                  draft.categoryId = null;
                  resetCat = true;
                }
              }
              renderEditForm();
              if (resetCat) {
                app.showToast('分类已重置，请重新选择');
              }
            };
          });

          container.querySelector('#editAmtInput').oninput = (e) => { draft.amountText = e.target.value; };
          container.querySelector('#editPurposeInput').oninput = (e) => { draft.purpose = e.target.value; };
          container.querySelector('#editPaySelect').onchange = (e) => { draft.paymentMethod = e.target.value; };
          container.querySelector('#editNoteInput').oninput = (e) => { draft.note = e.target.value; };

          container.querySelector('#editDateBtn').onclick = (e) => {
            Components.openSingleDatePopover(e.currentTarget, {
              value: draft.date,
              onSelect(ymd) {
                draft.date = ymd;
                renderEditForm();
              }
            });
          };

          container.querySelector('#editTimeBtn').onclick = (e) => {
            Components.openTimeWheelPopover(e.currentTarget, {
              value: draft.time,
              onConfirm(tm) {
                draft.time = tm;
                renderEditForm();
              }
            });
          };

          container.querySelector('#btnEditCloseX').onclick = requestCloseEditModal;
          container.querySelector('#btnEditCancel').onclick = requestCloseEditModal;
          container.querySelector('#btnEditSave').onclick = saveEditedBill;
        }

        function saveEditedBill() {
          editErrors = {};
          const amtRes = Domain.parseAmountToCent(draft.amountText);
          if (!amtRes.ok) editErrors.amount = amtRes.error;
          if (!draft.purpose.trim()) editErrors.purpose = '请填写用途说明';

          const cat = app.state.data.categories.find((c) => c.id === draft.categoryId);
          const canKeepLegacyDisabled = cat && !cat.enabled && draft.categoryId === origSnapshot.categoryId;
          if (!cat || (!cat.enabled && !canKeepLegacyDisabled) || !Domain.isCategoryCompatible(cat, draft.type)) {
            editErrors.category = '请选择兼容且启用的分类';
          }

          if (Object.keys(editErrors).length > 0) {
            renderEditForm();
            return;
          }

          if (app.state.demoState === 'save_failed') {
            editErrors.banner = '保存失败：模拟写入异常，弹层不会关闭且您的修改已全部保留，请切换正常状态后重试。';
            renderEditForm();
            return;
          }

          bill.type = draft.type;
          bill.amountCent = amtRes.cent;
          bill.merchantOrPurpose = draft.purpose.trim();
          bill.categoryId = draft.categoryId;
          bill.timePrecision = draft.time ? 'SECOND' : 'DATE';
          bill.occurredAt = draft.time ? `${draft.date}T${draft.time}:00` : `${draft.date}T00:00:00`;
          bill.tagIds = [...draft.tagIds];
          bill.paymentMethod = draft.paymentMethod;
          bill.note = draft.note.trim();
          bill.updatedAt = `${DEMO_TODAY}T14:40:00`;

          cleanupAndClose();

          const nextView = Domain.computeBillsPageView(app.state.data, app.state.billsView);
          const stillVisible = nextView.listBills.some((b) => b.id === bill.id);

          if (stillVisible) {
            outOfFilterEditedBill = null;
            flashBillId = bill.id;
            renderBillsPage(true);
            setTimeout(() => {
              if (flashBillId === bill.id) flashBillId = null;
              document.getElementById(`bill-row-${bill.id}`)?.classList.remove('flash-highlight');
            }, 2000);
            app.showToast('账单修改已保存');
          } else {
            outOfFilterEditedBill = { id: bill.id, purpose: bill.merchantOrPurpose };
            renderBillsPage(true);
          }
        }

        renderEditForm();
      }
    });
  }

  function openDeleteBillConfirm(billId, triggerEl) {
    const app = window.StarFlow.App;
    const bill = app.state.data.bills.find((b) => b.id === billId);
    if (!bill) return;

    Components.openModal({
      sizeClass: 'modal-sm',
      triggerEl,
      html: `
        <div class="modal-header">
          <h3 class="modal-title">确认删除账单？</h3>
          <button type="button" class="icon-btn" id="btnDelCancelX" aria-label="取消">${icon('close')}</button>
        </div>
        <div class="modal-body">
          <p style="margin:0 0 10px;">删除后不可撤销，图表与汇总将立即重新计算：</p>
          <div class="surface-card" style="padding:10px 14px;box-shadow:none;font-size:13px;">
            <div><strong>${Domain.escapeHtml(bill.merchantOrPurpose)}</strong></div>
            <div class="num" style="color:var(--text-secondary);margin-top:4px;">
              ${Domain.getBillDateStr(bill)} · ${Domain.formatSignedBillAmount(bill.amountCent, bill.type)}
            </div>
          </div>
          <div id="delBillErr" class="field-error-msg hidden" style="margin-top:8px;"></div>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn" id="btnDelCancel">取消</button>
          <button type="button" class="btn btn-danger" id="btnDelConfirm">确认删除</button>
        </div>
      `,
      onMount(dialog) {
        dialog.querySelector('#btnDelCancelX').onclick = () => Components.closeModal(true);
        dialog.querySelector('#btnDelCancel').onclick = () => Components.closeModal(true);
        dialog.querySelector('#btnDelConfirm').onclick = () => {
          if (app.state.demoState === 'save_failed') {
            const err = dialog.querySelector('#delBillErr');
            err.textContent = '删除失败：模拟写入异常，未删除该账单。';
            err.classList.remove('hidden');
            return;
          }
          app.state.data.bills = app.state.data.bills.filter((b) => b.id !== bill.id);
          Components.closeModal(false);
          renderBillsPage(true);
          app.showToast('已删除该笔账单');
        };
      }
    });
  }

  window.StarFlow.PageBills = {
    createInitialBillsViewState,
    renderBillsPage,
    highlightAndScrollToBill,
    openEditBillModal
  };
})();
