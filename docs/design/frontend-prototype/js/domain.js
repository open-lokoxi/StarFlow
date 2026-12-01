/* ==========================================================================
   星记 StarFlow — 核心领域与算法纯函数模块
   包含：精确分值金额校验、日期与周期分桶、分类/标签匹配、公共筛选、排序分组、统计与导入校验
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};
  const { DEMO_TODAY } = window.StarFlow.MockData;

  const MAX_AMOUNT_CENT = 9000000000000; // 9,000,000,000,000 分上限

  function escapeHtml(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  /**
   * 高亮名称中的搜索命中片段（忽略大小写，安全转义）
   */
  function highlightMatch(text, keyword) {
    const raw = String(text || '');
    const q = String(keyword || '').trim();
    if (!q) return escapeHtml(raw);
    const lowerRaw = raw.toLowerCase();
    const lowerQ = q.toLowerCase();
    const idx = lowerRaw.indexOf(lowerQ);
    if (idx < 0) return escapeHtml(raw);
    const before = raw.slice(0, idx);
    const match = raw.slice(idx, idx + q.length);
    const after = raw.slice(idx + q.length);
    return `${escapeHtml(before)}<mark class="hl">${escapeHtml(match)}</mark>${escapeHtml(after)}`;
  }

  /**
   * 分类与标签同名归一化：去首尾空白 + 拉丁字母转小写
   */
  function normalizeMetaName(name) {
    return String(name || '').trim().replace(/[A-Z]/g, (ch) => ch.toLowerCase());
  }

  /**
   * 严格解析十进制人民币字符串为整数分（拒绝 0、负数、科学计数法、超过两位小数、非法字符）
   */
  function parseAmountToCent(rawInput) {
    const raw = String(rawInput == null ? '' : rawInput).trim();
    if (!raw) {
      return { ok: false, error: '请输入账单金额' };
    }
    if (/[eE]/.test(raw) || /infinity|nan/i.test(raw)) {
      return { ok: false, error: '金额不支持科学计数法或特殊数值' };
    }
    if (raw.startsWith('-')) {
      return { ok: false, error: '金额不能为负数，请通过支出/收入切换方向' };
    }
    if (!/^\d+(\.\d+)?$/.test(raw)) {
      if (/^\d+\.\d*$/.test(raw)) {
        return { ok: false, error: '请补全小数位或移除末尾小数点' };
      }
      return { ok: false, error: '请输入合法的数字金额（如 36 或 36.50）' };
    }
    const parts = raw.split('.');
    const intPart = parts[0];
    const decPart = parts[1] || '';
    if (decPart.length > 2) {
      return { ok: false, error: '人民币金额最多支持两位小数' };
    }
    const paddedDec = (decPart + '00').slice(0, 2);
    // 防止超大位数溢出 Number.MAX_SAFE_INTEGER
    if (intPart.replace(/^0+/, '').length > 11) {
      return { ok: false, error: '金额超出单笔上限（最高 900 亿元）' };
    }
    const cent = Number(intPart) * 100 + Number(paddedDec);
    if (!Number.isSafeInteger(cent) || cent > MAX_AMOUNT_CENT) {
      return { ok: false, error: '金额超出单笔上限' };
    }
    if (cent <= 0) {
      return { ok: false, error: '金额必须大于 0.00 元' };
    }
    return { ok: true, cent };
  }

  function formatCentPlain(cent) {
    const abs = Math.abs(Math.round(Number(cent) || 0));
    const yuan = Math.floor(abs / 100);
    const rem = String(abs % 100).padStart(2, '0');
    const yuanStr = yuan.toString().replace(/\B(?=(\d{3})+(?!\d))/g, ',');
    return `${yuanStr}.${rem}`;
  }

  function formatYuan(cent) {
    const sign = cent < 0 ? '-' : '';
    return `${sign}¥${formatCentPlain(cent)}`;
  }

  function formatSignedBillAmount(cent, type) {
    const prefix = type === 'INCOME' ? '+' : '-';
    return `${prefix}¥${formatCentPlain(cent)}`;
  }

  function centToInputString(cent) {
    const abs = Math.abs(Math.round(Number(cent) || 0));
    return (abs / 100).toFixed(2);
  }

  /* ==========================================================================
     日期与时间工具（本地日历语义，无时区漂移）
     ========================================================================== */

  function parseYmd(dateStr) {
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(dateStr || '').trim());
    if (!m) return null;
    const y = Number(m[1]);
    const mo = Number(m[2]);
    const d = Number(m[3]);
    if (mo < 1 || mo > 12 || d < 1 || d > 31) return null;
    const dt = new Date(y, mo - 1, d);
    if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d) {
      return null;
    }
    return { y, m: mo, d, dateObj: dt };
  }

  function toYmd(dateObj) {
    const y = dateObj.getFullYear();
    const m = String(dateObj.getMonth() + 1).padStart(2, '0');
    const d = String(dateObj.getDate()).padStart(2, '0');
    return `${y}-${m}-${d}`;
  }

  function addDays(ymd, deltaDays) {
    const p = parseYmd(ymd);
    if (!p) return ymd;
    const next = new Date(p.y, p.m - 1, p.d + deltaDays);
    return toYmd(next);
  }

  function addMonths(ymObj, delta) {
    const dt = new Date(ymObj.year, ymObj.month - 1 + delta, 1);
    return { year: dt.getFullYear(), month: dt.getMonth() + 1 };
  }

  function daysInMonth(year, month) {
    return new Date(year, month, 0).getDate();
  }

  function formatChineseDate(ymd) {
    const p = parseYmd(ymd);
    if (!p) return ymd;
    return `${p.y}年${p.m}月${p.d}日`;
  }

  function getRelativeDayLabel(ymd, todayYmd = DEMO_TODAY) {
    if (ymd === todayYmd) return '今天';
    if (ymd === addDays(todayYmd, -1)) return '昨天';
    if (ymd === addDays(todayYmd, -2)) return '前天';
    const p = parseYmd(ymd);
    if (!p) return '';
    const names = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
    return names[p.dateObj.getDay()];
  }

  /**
   * 提取账单发生日期与显示时间（未知时间绝不显示为 00:00）
   */
  function getBillDateStr(bill) {
    return String(bill.occurredAt || '').slice(0, 10);
  }

  function getBillTimeDisplay(bill) {
    if (bill.timePrecision === 'DATE') {
      return '未记录时间';
    }
    const timePart = String(bill.occurredAt || '').slice(11, 16);
    return timePart || '未记录时间';
  }

  /**
   * 解析日历顶部可编辑年月输入（支持“2026年11月”“2026-11”“2026/11”“2026.11”）
   */
  function parseEditableYearMonth(input) {
    const s = String(input || '').trim();
    const m = /^(\d{4})\s*(?:年|[-/.])\s*(\d{1,2})\s*月?$/.exec(s);
    if (!m) return null;
    const year = Number(m[1]);
    const month = Number(m[2]);
    if (year < 1990 || year > 2099 || month < 1 || month > 12) return null;
    return { year, month };
  }

  /**
   * 周一为一周起点（1..7 对应 周一..周日）
   */
  function getIsoWeekday(ymd) {
    const p = parseYmd(ymd);
    const day = p.dateObj.getDay();
    return day === 0 ? 7 : day;
  }

  function getMondayOfWeek(ymd) {
    const wd = getIsoWeekday(ymd);
    return addDays(ymd, -(wd - 1));
  }

  function daysBetweenInclusive(startYmd, endYmd) {
    const sp = parseYmd(startYmd);
    const ep = parseYmd(endYmd);
    if (!sp || !ep) return 1;
    const diff = Math.round((ep.dateObj.getTime() - sp.dateObj.getTime()) / 86400000);
    return Math.max(1, diff + 1);
  }

  /**
   * 按外层范围跨度自动选择粒度（规格第 10.5 节）：
   * 1 天 -> DAY；2–7 天 -> WEEK（按日柱展示）；8–31 天 -> WEEK；32–365 天 -> MONTH；超过一年 -> YEAR
   */
  function getAutoGranularity(outerStart, outerEnd) {
    const spanDays = daysBetweenInclusive(outerStart, outerEnd);
    if (spanDays <= 1) return 'DAY';
    if (spanDays <= 31) return 'WEEK';
    if (spanDays <= 365) return 'MONTH';
    return 'YEAR';
  }

  /**
   * 公共筛选类型与图表 2 收/支/总切换的唯一派生关系（绝不维护双份独立类型状态）
   */
  function getDerivedTypeMetric(types) {
    const arr = Array.isArray(types) ? types : [];
    if (arr.length === 1 && arr[0] === 'INCOME') return 'INCOME';
    if (arr.length === 1 && arr[0] === 'EXPENSE') return 'EXPENSE';
    return 'TOTAL';
  }

  /**
   * 在外层时间范围 [outerStart, outerEnd] 约束内生成周期分桶与边界步进可用性
   */
  function getPeriodInfoWithinOuter(mode, anchorDate, outerRange) {
    const oStart = outerRange.start;
    const oEnd = outerRange.end;
    let clampedAnchor = anchorDate;
    if (clampedAnchor < oStart) clampedAnchor = oStart;
    if (clampedAnchor > oEnd) clampedAnchor = oEnd;

    const p = parseYmd(clampedAnchor) || parseYmd(DEMO_TODAY);
    const buckets = [];

    if (mode === 'DAY') {
      const dp = parseYmd(clampedAnchor);
      buckets.push({
        key: `D-${clampedAnchor}`,
        label: `${dp.m}/${dp.d}`,
        shortLabel: `${dp.m}/${dp.d}`,
        fullLabel: formatChineseDate(clampedAnchor),
        start: clampedAnchor,
        endInclusive: clampedAnchor,
        endExclusive: addDays(clampedAnchor, 1)
      });
      return {
        mode: 'DAY',
        title: clampedAnchor,
        navLabel: clampedAnchor,
        rawStart: clampedAnchor,
        rawEndInclusive: clampedAnchor,
        start: clampedAnchor,
        endInclusive: clampedAnchor,
        canStepPrev: clampedAnchor > oStart,
        canStepNext: clampedAnchor < oEnd,
        buckets
      };
    }

    if (mode === 'YEAR') {
      const rawStart = `${p.y}-01-01`;
      const rawEndInclusive = `${p.y}-12-31`;
      const clippedStart = rawStart < oStart ? oStart : rawStart;
      const clippedEnd = rawEndInclusive > oEnd ? oEnd : rawEndInclusive;

      for (let m = 1; m <= 12; m++) {
        const mStart = `${p.y}-${String(m).padStart(2, '0')}-01`;
        const mEnd = `${p.y}-${String(m).padStart(2, '0')}-${String(daysInMonth(p.y, m)).padStart(2, '0')}`;
        if (mEnd < oStart || mStart > oEnd) continue;
        const bStart = mStart < oStart ? oStart : mStart;
        const bEndInc = mEnd > oEnd ? oEnd : mEnd;
        buckets.push({
          key: `Y-${p.y}-${m}`,
          label: `${m}月`,
          fullLabel: `${p.y}年${m}月（${bStart} ~ ${bEndInc}）`,
          start: bStart,
          endInclusive: bEndInc,
          endExclusive: addDays(bEndInc, 1)
        });
      }

      return {
        mode: 'YEAR',
        title: `${p.y}年`,
        navLabel: `${p.y}`,
        rawStart,
        rawEndInclusive,
        start: clippedStart,
        endInclusive: clippedEnd,
        canStepPrev: rawStart > oStart,
        canStepNext: rawEndInclusive < oEnd,
        buckets
      };
    }

    if (mode === 'WEEK') {
      const monday = getMondayOfWeek(clampedAnchor);
      const sunday = addDays(monday, 6);
      const clippedStart = monday < oStart ? oStart : monday;
      const clippedEnd = sunday > oEnd ? oEnd : sunday;
      const dayLabels = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'];

      for (let i = 0; i < 7; i++) {
        const d = addDays(monday, i);
        if (d < clippedStart || d > clippedEnd) continue;
        const dp = parseYmd(d);
        buckets.push({
          key: `W-${d}`,
          label: `${dayLabels[i]} ${dp.m}/${dp.d}`,
          shortLabel: `${dp.m}/${dp.d}`,
          fullLabel: formatChineseDate(d),
          start: d,
          endInclusive: d,
          endExclusive: addDays(d, 1)
        });
      }

      const navLabel = clippedStart === clippedEnd
        ? clippedStart
        : `${clippedStart} ~ ${clippedEnd.slice(5)}`;

      return {
        mode: 'WEEK',
        title: navLabel,
        navLabel,
        rawStart: monday,
        rawEndInclusive: sunday,
        start: clippedStart,
        endInclusive: clippedEnd,
        canStepPrev: monday > oStart,
        canStepNext: sunday < oEnd,
        buckets
      };
    }

    // 默认 MONTH：自然月与外层时间范围取交集后按周一..周日切桶
    const rawStart = `${p.y}-${String(p.m).padStart(2, '0')}-01`;
    const lastDay = daysInMonth(p.y, p.m);
    const rawEndInclusive = `${p.y}-${String(p.m).padStart(2, '0')}-${String(lastDay).padStart(2, '0')}`;
    const clippedStart = rawStart < oStart ? oStart : rawStart;
    const clippedEnd = rawEndInclusive > oEnd ? oEnd : rawEndInclusive;
    const clippedEndExclusive = addDays(clippedEnd, 1);

    let cursor = clippedStart;
    let idx = 1;
    while (cursor < clippedEndExclusive) {
      const wd = getIsoWeekday(cursor);
      const daysToNextMonday = 8 - wd;
      const nextMonday = addDays(cursor, daysToNextMonday);
      const bucketEndExc = nextMonday < clippedEndExclusive ? nextMonday : clippedEndExclusive;
      const bucketEndInc = addDays(bucketEndExc, -1);
      const cp = parseYmd(cursor);
      const ep = parseYmd(bucketEndInc);
      const label = cursor === bucketEndInc
        ? `${cp.m}/${cp.d}`
        : `${cp.m}/${cp.d}–${ep.m}/${ep.d}`;
      buckets.push({
        key: `M-${p.y}-${p.m}-${idx++}`,
        label,
        shortLabel: label,
        fullLabel: cursor === bucketEndInc
          ? formatChineseDate(cursor)
          : `${formatChineseDate(cursor)} 至 ${formatChineseDate(bucketEndInc)}`,
        start: cursor,
        endInclusive: bucketEndInc,
        endExclusive: bucketEndExc
      });
      cursor = bucketEndExc;
    }

    const ymStr = `${p.y}-${String(p.m).padStart(2, '0')}`;
    return {
      mode: 'MONTH',
      title: `${p.y}年${p.m}月`,
      navLabel: ymStr,
      rawStart,
      rawEndInclusive,
      start: clippedStart,
      endInclusive: clippedEnd,
      canStepPrev: rawStart > oStart,
      canStepNext: rawEndInclusive < oEnd,
      buckets
    };
  }

  /* ==========================================================================
     分类与标签索引、使用频次与排序
     ========================================================================== */

  function computeUsageCounts(bills) {
    const catCounts = {};
    const tagCounts = {};
    for (const b of bills) {
      if (b.categoryId) {
        catCounts[b.categoryId] = (catCounts[b.categoryId] || 0) + 1;
      }
      if (Array.isArray(b.tagIds)) {
        for (const tid of b.tagIds) {
          tagCounts[tid] = (tagCounts[tid] || 0) + 1;
        }
      }
    }
    return { catCounts, tagCounts };
  }

  function isCategoryCompatible(cat, billType) {
    if (!cat) return false;
    if (!billType || billType === 'ALL') return true;
    return cat.scope === 'BOTH' || cat.scope === billType;
  }

  /**
   * 选择器内分类排序：仅启用且兼容，按使用次数降序，相同按中文名称稳定排序
   */
  function getCompatibleCategoriesForSelector(categories, bills, billType) {
    const { catCounts } = computeUsageCounts(bills);
    const collator = new Intl.Collator('zh-CN');
    return categories
      .filter((c) => c.enabled && isCategoryCompatible(c, billType))
      .map((c) => ({ ...c, usageCount: catCounts[c.id] || 0 }))
      .sort((a, b) => {
        if (b.usageCount !== a.usageCount) return b.usageCount - a.usageCount;
        return collator.compare(a.name, b.name);
      });
  }

  /**
   * 管理弹层分类/标签排序：按中文 Collator 排序，启用与停用同序列展示
   */
  function sortMetadataByLocale(items) {
    const collator = new Intl.Collator('zh-CN');
    return [...items].sort((a, b) => {
      const cmp = collator.compare(a.name, b.name);
      return cmp !== 0 ? cmp : String(a.id).localeCompare(String(b.id));
    });
  }

  function getPaymentLabel(code, paymentMethods) {
    if (!code) return '未指定';
    const found = (paymentMethods || []).find((p) => p.value === code);
    return found ? found.label : code;
  }

  /* ==========================================================================
     公共筛选、统计联动与排序分组算法（开发文档第 8 章 & UI 规格第 10 章）
     ========================================================================== */

  /**
   * 过滤满足公共筛选（不含日期范围）的基础集合 base
   */
  function filterBillsByPublicQuery(bills, query, categoryMap, tagMap) {
    const types = query.types || []; // [] 表示全部，否则如 ['EXPENSE']
    const categoryIds = query.categoryIds || [];
    const tagIds = query.tagIds || [];
    const kw = String(query.keyword || '').trim().toLowerCase();
    const importBatchId = query.importBatchId || null;

    return bills.filter((bill) => {
      if (importBatchId && bill.importBatchId !== importBatchId) {
        return false;
      }
      if (types.length > 0 && !types.includes(bill.type)) {
        return false;
      }
      if (categoryIds.length > 0 && !categoryIds.includes(bill.categoryId)) {
        return false;
      }
      // 同组多标签 OR：任一命中即可
      if (tagIds.length > 0) {
        const bTags = bill.tagIds || [];
        const hasAny = tagIds.some((tid) => bTags.includes(tid));
        if (!hasAny) return false;
      }
      if (kw) {
        const catName = categoryMap.get(bill.categoryId)?.name || '';
        const billTagNames = (bill.tagIds || [])
          .map((id) => tagMap.get(id)?.name || '')
          .join(' ');
        const haystack = `${bill.merchantOrPurpose || ''} ${bill.note || ''} ${catName} ${billTagNames}`.toLowerCase();
        if (!haystack.includes(kw)) return false;
      }
      return true;
    });
  }

  function sortBills(bills, sortKey) {
    const list = [...bills];
    list.sort((a, b) => {
      if (sortKey === 'occurredAsc') {
        if (a.occurredAt !== b.occurredAt) return a.occurredAt.localeCompare(b.occurredAt);
        if (a.createdAt !== b.createdAt) return a.createdAt.localeCompare(b.createdAt);
        return a.id.localeCompare(b.id);
      }
      if (sortKey === 'createdDesc') {
        if (a.createdAt !== b.createdAt) return b.createdAt.localeCompare(a.createdAt);
        if (a.occurredAt !== b.occurredAt) return b.occurredAt.localeCompare(a.occurredAt);
        return a.id.localeCompare(b.id);
      }
      if (sortKey === 'amountDesc') {
        if (b.amountCent !== a.amountCent) return b.amountCent - a.amountCent;
        if (a.occurredAt !== b.occurredAt) return b.occurredAt.localeCompare(a.occurredAt);
        return a.id.localeCompare(b.id);
      }
      if (sortKey === 'amountAsc') {
        if (a.amountCent !== b.amountCent) return a.amountCent - b.amountCent;
        if (a.occurredAt !== b.occurredAt) return b.occurredAt.localeCompare(a.occurredAt);
        return a.id.localeCompare(b.id);
      }
      // 默认 occurredDesc：occurredAt DESC -> createdAt DESC -> id
      if (a.occurredAt !== b.occurredAt) return b.occurredAt.localeCompare(a.occurredAt);
      if (a.createdAt !== b.createdAt) return b.createdAt.localeCompare(a.createdAt);
      return a.id.localeCompare(b.id);
    });
    return list;
  }

  function isAmountSort(sortKey) {
    return sortKey === 'amountDesc' || sortKey === 'amountAsc';
  }

  /**
   * 按发生日期分组（仅用于时间类排序；日期组标题不计算收入/支出净额展示，但保留日支出供右侧导航轨气泡使用）
   */
  function groupBillsByDate(sortedBills) {
    const groups = [];
    const groupMap = new Map();
    for (const bill of sortedBills) {
      const dateStr = getBillDateStr(bill);
      let g = groupMap.get(dateStr);
      if (!g) {
        g = {
          date: dateStr,
          month: Number(dateStr.slice(5, 7)),
          year: Number(dateStr.slice(0, 4)),
          chineseDate: formatChineseDate(dateStr),
          relativeLabel: getRelativeDayLabel(dateStr),
          bills: [],
          expenseCent: 0
        };
        groupMap.set(dateStr, g);
        groups.push(g);
      }
      g.bills.push(bill);
      if (bill.type === 'EXPENSE') {
        g.expenseCent += bill.amountCent;
      }
    }
    return groups;
  }

  /**
   * 一次计算构建账单详细页完整联动视图：
   * - 外层时间范围约束全部摘要、双图表与明细列表（清空=全范围）
   * - 按外层跨度自动选择粒度，支持手动覆盖与恢复自动
   * - 图表 2 收/支/总与公共筛选类型共享唯一状态 query.types
   */
  function computeBillsPageView(stateData, billsViewState) {
    const categoryMap = new Map(stateData.categories.map((c) => [c.id, c]));
    const tagMap = new Map(stateData.tags.map((t) => [t.id, t]));

    const {
      outerRange,          // { start, end } | null（null 表示全范围）
      granularityOverride, // 'YEAR' | 'MONTH' | 'WEEK' | null
      anchorDate,
      selection,           // { kind: 'NONE' | 'BAR' | 'DAY', bucketKey?, start?, end?, date? }
      query,
      sortKey
    } = billsViewState;

    // 计算全范围基线（清空外层时间范围时等于全账本时间范围直至今天）
    let earliestBillDate = '2026-01-01';
    if (stateData.bills.length > 0) {
      let minD = DEMO_TODAY;
      for (const b of stateData.bills) {
        const d = getBillDateStr(b);
        if (d && d < minD) minD = d;
      }
      earliestBillDate = minD;
    }

    const effectiveOuter = (outerRange && outerRange.start && outerRange.end)
      ? { start: outerRange.start, end: outerRange.end, isCustom: true }
      : { start: earliestBillDate, end: DEMO_TODAY, isCustom: false };

    const spanDays = daysBetweenInclusive(effectiveOuter.start, effectiveOuter.end);
    const autoMode = getAutoGranularity(effectiveOuter.start, effectiveOuter.end);
    const singleDayForced = spanDays === 1;
    const isAutoGranularity = singleDayForced || !granularityOverride;
    const effectiveMode = singleDayForced ? 'DAY' : (granularityOverride || autoMode);

    let clampedAnchor = anchorDate || effectiveOuter.end;
    if (clampedAnchor < effectiveOuter.start) clampedAnchor = effectiveOuter.start;
    if (clampedAnchor > effectiveOuter.end) clampedAnchor = effectiveOuter.end;

    const periodInfo = getPeriodInfoWithinOuter(effectiveMode, clampedAnchor, effectiveOuter);
    const derivedMetric = getDerivedTypeMetric(query.types);

    // 非收支类型公共筛选（分类、标签、关键词、导入批次），用于保持外层摘要与柱状图双柱高度不因单选收/支而塌缩归零
    const nonTypeQuery = { ...query, types: [] };
    const nonTypeMatchedBills = filterBillsByPublicQuery(stateData.bills, nonTypeQuery, categoryMap, tagMap);
    const outerScopedNonTypeBills = nonTypeMatchedBills.filter((bill) => {
      const d = getBillDateStr(bill);
      return d >= effectiveOuter.start && d <= effectiveOuter.end;
    });

    // 完整公共筛选（含收/支类型、分类、标签、关键词、导入批次）
    const publicMatchedBills = filterBillsByPublicQuery(stateData.bills, query, categoryMap, tagMap);

    // 外层时间范围过滤（图表与列表的最外层约束）
    const outerScopedBills = publicMatchedBills.filter((bill) => {
      const d = getBillDateStr(bill);
      return d >= effectiveOuter.start && d <= effectiveOuter.end;
    });

    // 1. 顶部摘要固定按最外层时间范围计算，不随图表内子范围或单柱收/支点击归零
    let outerIncomeCent = 0;
    let outerExpenseCent = 0;
    for (const bill of outerScopedNonTypeBills) {
      if (bill.type === 'INCOME') outerIncomeCent += bill.amountCent;
      else outerExpenseCent += bill.amountCent;
    }

    // 2. 图表 1 当前子周期分桶汇总（保留收/支双柱，使点击支出柱或收入柱可随时双向切换筛选）
    const bucketTotals = periodInfo.buckets.map((bucket) => ({
      bucket,
      incomeCent: 0,
      expenseCent: 0,
      dayHighlightIncomeRatio: 0,
      dayHighlightExpenseRatio: 0
    }));

    for (const bill of outerScopedNonTypeBills) {
      const d = getBillDateStr(bill);
      if (d >= periodInfo.start && d <= periodInfo.endInclusive) {
        const bt = bucketTotals.find((item) => d >= item.bucket.start && d <= item.bucket.endInclusive);
        if (bt) {
          if (bill.type === 'INCOME') bt.incomeCent += bill.amountCent;
          else bt.expenseCent += bill.amountCent;
        }
      }
    }

    // 3. 图表 2 每日消费热力点阵（严格切割在 effectiveOuter 范围内）
    const anchorYear = (parseYmd(clampedAnchor) || parseYmd(DEMO_TODAY)).y;
    const dailyMap = new Map();
    for (const bill of outerScopedBills) {
      const d = getBillDateStr(bill);
      if (d.startsWith(`${anchorYear}-`)) {
        let entry = dailyMap.get(d);
        if (!entry) {
          entry = { date: d, incomeCent: 0, expenseCent: 0 };
          dailyMap.set(d, entry);
        }
        if (bill.type === 'INCOME') entry.incomeCent += bill.amountCent;
        else entry.expenseCent += bill.amountCent;
      }
    }

    function getMetricValue(entry) {
      if (!entry) return 0;
      if (derivedMetric === 'INCOME') return entry.incomeCent;
      if (derivedMetric === 'TOTAL') return entry.incomeCent + entry.expenseCent;
      return entry.expenseCent;
    }

    let maxDailyMetricCent = 0;
    let maxDailyNetIncomeCent = 0;
    let maxDailyNetExpenseCent = 0;
    for (const entry of dailyMap.values()) {
      const val = getMetricValue(entry);
      if (val > maxDailyMetricCent) maxDailyMetricCent = val;
      const net = entry.incomeCent - entry.expenseCent;
      if (net > maxDailyNetIncomeCent) maxDailyNetIncomeCent = net;
      if (net < 0 && -net > maxDailyNetExpenseCent) maxDailyNetExpenseCent = -net;
    }

    // 4. 若当前选中单日 DAY，计算所属柱桶的日占比高亮
    if (selection && selection.kind === 'DAY' && selection.date) {
      const dayEntry = dailyMap.get(selection.date) || { incomeCent: 0, expenseCent: 0 };
      for (const bt of bucketTotals) {
        if (selection.date >= bt.bucket.start && selection.date <= bt.bucket.endInclusive) {
          bt.dayHighlightIncomeRatio = bt.incomeCent > 0
            ? Math.min(1, Math.max(0, dayEntry.incomeCent / bt.incomeCent))
            : 0;
          bt.dayHighlightExpenseRatio = bt.expenseCent > 0
            ? Math.min(1, Math.max(0, dayEntry.expenseCent / bt.expenseCent))
            : 0;
        }
      }
    }

    // 5. 当前选中子范围（由周期导航 ‹ 2026-11 › 或柱/日点击驱动，且严格限制在外层范围内）
    let activeRangeStart = periodInfo.start;
    let activeRangeEnd = periodInfo.endInclusive;

    if (selection && selection.kind === 'BAR' && selection.start && selection.end) {
      activeRangeStart = selection.start < effectiveOuter.start ? effectiveOuter.start : selection.start;
      activeRangeEnd = selection.end > effectiveOuter.end ? effectiveOuter.end : selection.end;
    } else if (selection && selection.kind === 'DAY' && selection.date) {
      if (selection.date >= effectiveOuter.start && selection.date <= effectiveOuter.end) {
        activeRangeStart = selection.date;
        activeRangeEnd = selection.date;
      }
    }

    const listBills = outerScopedBills.filter((bill) => {
      const d = getBillDateStr(bill);
      return d >= activeRangeStart && d <= activeRangeEnd;
    });

    let activeSubIncomeCent = 0;
    let activeSubExpenseCent = 0;
    for (const bill of listBills) {
      if (bill.type === 'INCOME') activeSubIncomeCent += bill.amountCent;
      else activeSubExpenseCent += bill.amountCent;
    }

    // 未叠加公共筛选时，当前子周期是否有原始账单（用于区分“周期无账单”与“筛选无结果”）
    const rawPeriodCount = stateData.bills.filter((b) => {
      const d = getBillDateStr(b);
      return d >= periodInfo.start && d <= periodInfo.endInclusive;
    }).length;

    const hasPublicFilter = Boolean(
      (query.types && query.types.length > 0) ||
      (query.categoryIds && query.categoryIds.length > 0) ||
      (query.tagIds && query.tagIds.length > 0) ||
      String(query.keyword || '').trim() ||
      query.importBatchId
    );

    const hasAnyActiveFilter = Boolean(
      hasPublicFilter ||
      (selection && selection.kind !== 'NONE')
    );

    const sortedList = sortBills(listBills, sortKey);
    const flatMode = isAmountSort(sortKey);
    const dateGroups = flatMode ? [] : groupBillsByDate(sortedList);

    return {
      effectiveOuter,
      spanDays,
      autoMode,
      effectiveMode,
      isAutoGranularity,
      singleDayForced,
      clampedAnchor,
      derivedMetric,
      periodInfo,
      anchorYear,
      outerSummary: {
        incomeCent: outerIncomeCent,
        expenseCent: outerExpenseCent,
        balanceCent: outerIncomeCent - outerExpenseCent
      },
      subRangeSummary: {
        incomeCent: activeSubIncomeCent,
        expenseCent: activeSubExpenseCent,
        balanceCent: activeSubIncomeCent - activeSubExpenseCent
      },
      bucketTotals,
      dailyMap,
      maxDailyMetricCent,
      maxDailyNetIncomeCent,
      maxDailyNetExpenseCent,
      activeRange: { start: activeRangeStart, end: activeRangeEnd },
      listBills: sortedList,
      dateGroups,
      flatMode,
      rawPeriodCount,
      hasPublicFilter,
      hasAnyActiveFilter,
      categoryMap,
      tagMap
    };
  }

  /* ==========================================================================
     顶部 AI 自然语言录入本地演示解析器（明确未确认字段标注“待确认”，不编造猜测）
     ========================================================================== */

  function parseNaturalLanguageDemo(rawText, categories, tags) {
    const text = String(rawText || '').trim();
    if (!text) return null;

    // 识别类型
    let type = null;
    if (/(收入|工资|兼职|报酬|奖学金|生活费|转入|补贴|进账)/.test(text)) {
      type = 'INCOME';
    } else if (/(支出|午饭|午餐|早饭|早餐|晚饭|晚餐|买|花了|支付|地铁|打车|超市|咖啡|奶茶|聚餐|书|电费)/.test(text)) {
      type = 'EXPENSE';
    }

    // 识别金额
    let amountCent = null;
    const amtMatch = /(?:¥|￥)?\s*(\d+(?:\.\d{1,2})?)\s*(?:元|块)?/.exec(text.replace(/\d{1,2}:\d{2}/g, ''));
    if (amtMatch) {
      const parsed = parseAmountToCent(amtMatch[1]);
      if (parsed.ok) amountCent = parsed.cent;
    }

    // 识别日期
    let date = null;
    if (text.includes('今天')) date = DEMO_TODAY;
    else if (text.includes('昨天')) date = addDays(DEMO_TODAY, -1);
    else if (text.includes('前天')) date = addDays(DEMO_TODAY, -2);
    else {
      const dm = /(\d{4})[-年/](\d{1,2})[-月/](\d{1,2})/.exec(text);
      if (dm) {
        const ymd = `${dm[1]}-${String(dm[2]).padStart(2, '0')}-${String(dm[3]).padStart(2, '0')}`;
        if (parseYmd(ymd) && ymd <= DEMO_TODAY) date = ymd;
      }
    }
    // 如果提及了日常实时消费词但未写哪天，仍保持“待确认”或显式标注今天
    if (!date && /(午饭|午餐|早饭|晚饭|刚买)/.test(text)) {
      date = DEMO_TODAY;
    }

    // 识别时间
    let time = null;
    const tm = /\b([01]?\d|2[0-3]):([0-5]\d)\b/.exec(text);
    if (tm) {
      time = `${String(tm[1]).padStart(2, '0')}:${tm[2]}`;
    } else if (/(中午|午饭|午餐)/.test(text)) {
      time = '12:00';
      var timeApproximate = true;
    }

    // 识别支付方式
    let paymentMethod = null;
    if (/微信/.test(text)) paymentMethod = 'WECHAT';
    else if (/支付宝/.test(text)) paymentMethod = 'ALIPAY';
    else if (/银行卡|储蓄卡/.test(text)) paymentMethod = 'BANK_CARD';
    else if (/现金/.test(text)) paymentMethod = 'CASH';

    // 识别分类（仅匹配明确关键词，不确定则保持 null -> 显示“待确认”）
    let matchedCat = null;
    const effectiveType = type || 'EXPENSE';
    const catRules = [
      { re: /(午饭|午餐|早饭|早餐|晚饭|晚餐|食堂|火锅|面|餐)/, name: '餐饮' },
      { re: /(咖啡|拿铁|奶茶|果茶|水果)/, name: '饮品水果' },
      { re: /(地铁|公交|打车|高铁|车票|通勤)/, name: '交通' },
      { re: /(书|教材|讲义|打印|考研|资料)/, name: '学习资料' },
      { re: /(超市|纸巾|洗衣液|外套|日用)/, name: '日用购物' },
      { re: /(电影|游戏|演出)/, name: '休闲娱乐' },
      { re: /(电费|水费|网费|宿舍)/, name: '宿舍水电' },
      { re: /(兼职|助教|劳务)/, name: '兼职助研' },
      { re: /(生活费)/, name: '生活费' },
      { re: /(奖学金)/, name: '奖学金与补贴' }
    ];
    for (const rule of catRules) {
      if (rule.re.test(text)) {
        const found = categories.find((c) => c.enabled && c.name === rule.name && isCategoryCompatible(c, effectiveType));
        if (found) {
          matchedCat = found;
          break;
        }
      }
    }

    // 识别标签（#标签 或包含已有启用标签名）
    const matchedTags = [];
    for (const t of tags) {
      if (!t.enabled) continue;
      if (text.includes(`#${t.name}`) || text.includes(t.name)) {
        matchedTags.push(t);
      }
    }
    if (matchedTags.length === 0 && /(同学|食堂|图书馆|助教)/.test(text)) {
      const campus = tags.find((t) => t.enabled && t.name === '校园生活');
      if (campus) matchedTags.push(campus);
    }

    // 提炼用途
    let purpose = text
      .replace(/#\S+/g, '')
      .replace(/(微信支付|支付宝支付|微信|支付宝|银行卡|现金)/g, '')
      .replace(/\b([01]?\d|2[0-3]):([0-5]\d)\b/g, '')
      .replace(/(?:¥|￥)?\s*\d+(?:\.\d{1,2})?\s*(?:元|块)?/g, '')
      .replace(/[，,。；;]/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();

    return {
      rawText: text,
      type: type || null, // null -> 待确认
      amountCent: amountCent || null,
      purpose: purpose || null,
      date: date || null,
      time: time || null,
      timeApproximate: Boolean(timeApproximate),
      category: matchedCat || null,
      tags: matchedTags,
      paymentMethod: paymentMethod || null
    };
  }

  /* ==========================================================================
     CSV 解析与导入行校验、去重与 AI 增强冲突矩阵
     ========================================================================== */

  function parseCsvText(csvText) {
    const clean = String(csvText || '').replace(/^\uFEFF/, '').trim();
    if (!clean) return { headers: [], rows: [] };

    // 支持引号包裹字段与逗号分隔的标准 CSV 解析
    const rows = [];
    let curRow = [];
    let curVal = '';
    let inQuotes = false;

    for (let i = 0; i < clean.length; i++) {
      const ch = clean[i];
      const next = clean[i + 1];
      if (inQuotes) {
        if (ch === '"' && next === '"') {
          curVal += '"';
          i++;
        } else if (ch === '"') {
          inQuotes = false;
        } else {
          curVal += ch;
        }
      } else if (ch === '"') {
        inQuotes = true;
      } else if (ch === ',') {
        curRow.push(curVal.trim());
        curVal = '';
      } else if (ch === '\n' || (ch === '\r' && next === '\n')) {
        if (ch === '\r') i++;
        curRow.push(curVal.trim());
        if (curRow.some((cell) => cell !== '')) {
          rows.push(curRow);
        }
        curRow = [];
        curVal = '';
      } else {
        curVal += ch;
      }
    }
    curRow.push(curVal.trim());
    if (curRow.some((cell) => cell !== '')) {
      rows.push(curRow);
    }

    if (rows.length === 0) return { headers: [], rows: [] };
    return {
      headers: rows[0],
      rows: rows.slice(1)
    };
  }

  function autoDetectMapping(headers) {
    const used = new Set();
    const findCol = (patterns) => {
      // 按候选关键词优先级依次匹配：先精确相等，再包含匹配，且不抢占已匹配的列
      for (const p of patterns) {
        const exact = headers.find((h) => !used.has(h) && h === p);
        if (exact) {
          used.add(exact);
          return exact;
        }
      }
      for (const p of patterns) {
        const sub = headers.find((h) => !used.has(h) && h.toLowerCase().includes(p.toLowerCase()));
        if (sub) {
          used.add(sub);
          return sub;
        }
      }
      return '';
    };
    return {
      dateCol: findCol(['交易时间', '发生日期', '日期', '时间', 'date']),
      typeCol: findCol(['收/支', '收支类型', '类型', '收支', 'type']),
      amountCol: findCol(['金额', 'amount']),
      purposeCol: findCol(['商品说明', '用途', '商品', '交易对方', '摘要']),
      categoryCol: findCol(['交易分类', '分类', 'category']),
      noteCol: findCol(['备注', '附言', 'note']),
      paymentCol: findCol(['支付方式', '账户', '渠道']),
      tagCol: findCol(['标签', 'tag'])
    };
  }

  /**
   * 本地模拟 AI 分类建议（仅用于演示文件原分类与 AI 候选的 5 种决策组合，绝不联网）
   */
  function simulateLocalAiCategoryForRow(purposeText, type, categories) {
    const p = String(purposeText || '');
    const matchByName = (name) =>
      categories.find((c) => c.enabled && c.name === name && isCategoryCompatible(c, type)) || null;

    if (/(面|餐|食堂|三明治|早餐|午餐|晚餐|烤鱼)/.test(p)) return matchByName('餐饮');
    if (/(拿铁|咖啡|奶茶|果茶)/.test(p)) return matchByName('饮品水果');
    if (/(地铁|公交|乘车码|高铁|车票)/.test(p)) return matchByName('交通');
    if (/(算法|导论|真题|黄皮书|习题|讲义|教材)/.test(p)) return matchByName('学习资料');
    if (/(兼职|问卷|助教)/.test(p)) return matchByName('兼职助研');
    // 如“插线板与收纳盒”“星澜综合商户”“未知代收服务站”故意返回 null 以演示“有原分类但 AI 无结果”和“双方均无结果”
    return null;
  }

  function buildDedupFingerprint(type, datePart, amountCent, purpose) {
    const normPurpose = String(purpose || '').trim().toLowerCase();
    return `${type}|${datePart}|${amountCent}|${normPurpose}`;
  }

  /**
   * 构建或重算逐行导入草稿（严格执行校验、去重与 AI 冲突决策规则）
   */
  function buildImportPreviewRows(parsedCsv, mapping, options) {
    const { categories, existingBills, aiEnabled } = options;
    const headerIndex = new Map(parsedCsv.headers.map((h, i) => [h, i]));
    const getCell = (row, colName) => {
      if (!colName || !headerIndex.has(colName)) return '';
      return row[headerIndex.get(colName)] || '';
    };

    const existingFingerprints = new Set(
      existingBills.map((b) =>
        buildDedupFingerprint(b.type, getBillDateStr(b), b.amountCent, b.merchantOrPurpose)
      )
    );
    const seenInFile = new Set();

    return parsedCsv.rows.map((rawCells, idx) => {
      const rawDateTime = getCell(rawCells, mapping.dateCol);
      const rawType = getCell(rawCells, mapping.typeCol);
      const rawAmount = getCell(rawCells, mapping.amountCol).replace(/^[¥￥]/, '');
      const rawPurpose = getCell(rawCells, mapping.purposeCol) || '导入账单记录';
      const rawCatName = getCell(rawCells, mapping.categoryCol);
      const rawNote = getCell(rawCells, mapping.noteCol);
      const rawPay = getCell(rawCells, mapping.paymentCol);

      // 提取日期与可选时间
      let dateStr = '';
      let timeStr = '';
      const dtMatch = /^(\d{4}[-/]\d{1,2}[-/]\d{1,2})(?:\s+(\d{1,2}:\d{2})(?::\d{2})?)?/.exec(rawDateTime.trim());
      if (dtMatch) {
        const parts = dtMatch[1].split(/[-/]/);
        dateStr = `${parts[0]}-${parts[1].padStart(2, '0')}-${parts[2].padStart(2, '0')}`;
        if (dtMatch[2]) {
          const tp = dtMatch[2].split(':');
          timeStr = `${tp[0].padStart(2, '0')}:${tp[1]}`;
        }
      } else {
        dateStr = rawDateTime.trim();
      }

      let type = 'EXPENSE';
      if (/(收入|收|INCOME)/i.test(rawType)) type = 'INCOME';
      else if (/(支出|支|EXPENSE)/i.test(rawType)) type = 'EXPENSE';
      else type = '';

      let paymentMethod = '';
      if (/微信/.test(rawPay)) paymentMethod = 'WECHAT';
      else if (/支付宝/.test(rawPay)) paymentMethod = 'ALIPAY';
      else if (/银行/.test(rawPay)) paymentMethod = 'BANK_CARD';

      const rowDraft = {
        rowId: `imp-row-${idx + 1}`,
        rowNumber: idx + 1,
        rawCells,
        dateStr,
        timeStr,
        type: type || 'EXPENSE',
        rawTypeValid: Boolean(type),
        amountText: rawAmount,
        purpose: rawPurpose,
        note: rawNote,
        paymentMethod,
        fileCategoryName: rawCatName,
        fileCategoryId: null,
        aiCategoryId: null,
        selectedCategoryId: null,
        decisionState: 'RESOLVED', // RESOLVED | CONFLICT | PENDING
        decisionNote: '',
        isDuplicate: false,
        duplicateSource: '',
        isInvalid: false,
        invalidReason: '',
        explicitlySkippedInvalid: false,
        selected: true
      };

      revalidateImportRow(rowDraft, {
        categories,
        existingFingerprints,
        seenInFile,
        aiEnabled,
        preserveSelection: false
      });

      return rowDraft;
    });
  }

  /**
   * 单行重校验（用于初始生成或用户在预览表格内联修改日期/金额/用途后实时重算）
   */
  function revalidateImportRow(row, ctx) {
    const { categories, existingFingerprints, seenInFile, aiEnabled, preserveSelection } = ctx;
    const errors = [];

    if (!row.rawTypeValid && !row.type) {
      errors.push('收支类型无法识别');
    }
    const parsedDate = parseYmd(row.dateStr);
    if (!parsedDate) {
      errors.push('日期格式无效');
    } else if (row.dateStr > DEMO_TODAY) {
      errors.push('发生日期晚于今天（暂不支持未来账单）');
    }

    const parsedAmt = parseAmountToCent(row.amountText);
    if (!parsedAmt.ok) {
      errors.push(parsedAmt.error);
    }

    if (!String(row.purpose || '').trim()) {
      errors.push('用途不能为空');
    }

    row.amountCent = parsedAmt.ok ? parsedAmt.cent : 0;
    row.isInvalid = errors.length > 0;
    row.invalidReason = errors.join('；');

    // 匹配文件原分类与 AI 候选分类
    const normFileCat = normalizeMetaName(row.fileCategoryName);
    const fileCat = normFileCat
      ? categories.find(
          (c) => c.enabled && isCategoryCompatible(c, row.type) && normalizeMetaName(c.name) === normFileCat
        ) || null
      : null;
    row.fileCategoryId = fileCat ? fileCat.id : null;

    const aiCat = aiEnabled
      ? simulateLocalAiCategoryForRow(row.purpose, row.type, categories)
      : null;
    row.aiCategoryId = aiCat ? aiCat.id : null;

    // 若用户尚未手工确认分类，则按规格 11.4 冲突矩阵自动判定
    if (!row.userConfirmedCategory) {
      if (aiEnabled) {
        if (fileCat && aiCat) {
          if (fileCat.id === aiCat.id) {
            row.selectedCategoryId = fileCat.id;
            row.decisionState = 'RESOLVED';
            row.decisionNote = '一致 · 已自动采用';
          } else {
            row.selectedCategoryId = null;
            row.decisionState = 'CONFLICT';
            row.decisionNote = '分类冲突 · 待决策';
          }
        } else if (!fileCat && aiCat) {
          row.selectedCategoryId = aiCat.id;
          row.decisionState = 'RESOLVED';
          row.decisionNote = 'AI 补全 · 已自动采用';
        } else if (fileCat && !aiCat) {
          row.selectedCategoryId = fileCat.id;
          row.decisionState = 'RESOLVED';
          row.decisionNote = '采用文件分类';
        } else {
          row.selectedCategoryId = null;
          row.decisionState = 'PENDING';
          row.decisionNote = '待决策 · 需指定分类';
        }
      } else {
        // 普通导入（未开启 AI 或 AI 回退）
        if (fileCat) {
          row.selectedCategoryId = fileCat.id;
          row.decisionState = 'RESOLVED';
          row.decisionNote = '采用文件分类';
        } else {
          row.selectedCategoryId = null;
          row.decisionState = 'PENDING';
          row.decisionNote = '待指定分类';
        }
      }
    }

    // 疑似重复检测（仅对合法行检查已有账单与文件内前序合法行）
    row.isDuplicate = false;
    row.duplicateSource = '';
    if (!row.isInvalid && existingFingerprints) {
      const fp = buildDedupFingerprint(row.type, row.dateStr, row.amountCent, row.purpose);
      if (existingFingerprints.has(fp)) {
        row.isDuplicate = true;
        row.duplicateSource = '与账本已有记录疑似重复';
      } else if (seenInFile && seenInFile.has(fp)) {
        row.isDuplicate = true;
        row.duplicateSource = '与本文件前序行疑似重复';
      }
      if (seenInFile) {
        seenInFile.add(fp);
      }
    }

    if (!preserveSelection) {
      if (row.isInvalid) {
        row.selected = false;
      } else if (row.decisionState === 'CONFLICT' || row.decisionState === 'PENDING') {
        row.selected = true; // 冲突与待处理行默认选中，状态显示“待处理”
      } else if (row.isDuplicate) {
        row.selected = false; // 疑似重复默认不选中，允许用户手动勾选明确保留
      } else {
        row.selected = true;
      }
    } else if (row.isInvalid) {
      row.selected = false;
    }
  }

  window.StarFlow.Domain = {
    escapeHtml,
    highlightMatch,
    normalizeMetaName,
    parseAmountToCent,
    formatCentPlain,
    formatYuan,
    formatSignedBillAmount,
    centToInputString,
    parseYmd,
    toYmd,
    addDays,
    addMonths,
    daysInMonth,
    daysBetweenInclusive,
    formatChineseDate,
    getRelativeDayLabel,
    getBillDateStr,
    getBillTimeDisplay,
    parseEditableYearMonth,
    getAutoGranularity,
    getDerivedTypeMetric,
    getPeriodInfoWithinOuter,
    computeUsageCounts,
    isCategoryCompatible,
    getCompatibleCategoriesForSelector,
    sortMetadataByLocale,
    getPaymentLabel,
    filterBillsByPublicQuery,
    sortBills,
    isAmountSort,
    groupBillsByDate,
    computeBillsPageView,
    parseNaturalLanguageDemo,
    parseCsvText,
    autoDetectMapping,
    buildImportPreviewRows,
    revalidateImportRow
  };
})();
