/* ==========================================================================
   星记 StarFlow — 集中式虚构演示数据模块
   声明：以下全部为纯虚构校园/日常演示数据，不包含真实账单，不连接外部服务。
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};

  // 与设计规格一致的演示基准时间（2026年11月30日）
  const DEMO_TODAY = '2026-11-30';
  const DEMO_NOW_TIME = '14:32';

  const PAYMENT_METHODS = [
    { value: '', label: '未指定' },
    { value: 'WECHAT', label: '微信' },
    { value: 'ALIPAY', label: '支付宝' },
    { value: 'BANK_CARD', label: '银行卡' },
    { value: 'CASH', label: '现金' },
    { value: 'OTHER', label: '其他' }
  ];

  const INITIAL_CATEGORIES = [
    {
      id: 'cat-default',
      name: '默认分类',
      scope: 'BOTH',
      iconKey: 'inbox',
      colorHex: '#777777',
      enabled: true,
      builtIn: true,
      isSystemDefault: true
    },
    {
      id: 'cat-dining',
      name: '餐饮',
      scope: 'EXPENSE',
      iconKey: 'utensils',
      colorHex: '#D15B52',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-transit',
      name: '交通',
      scope: 'EXPENSE',
      iconKey: 'subway',
      colorHex: '#0071E3',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-shopping',
      name: '日用购物',
      scope: 'EXPENSE',
      iconKey: 'bag',
      colorHex: '#2E8BC0',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-study',
      name: '学习资料',
      scope: 'EXPENSE',
      iconKey: 'book',
      colorHex: '#6E59CF',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-fun',
      name: '休闲娱乐',
      scope: 'EXPENSE',
      iconKey: 'film',
      colorHex: '#C45A88',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-coffee',
      name: '饮品水果',
      scope: 'EXPENSE',
      iconKey: 'coffee',
      colorHex: '#B97559',
      enabled: true,
      builtIn: false
    },
    {
      id: 'cat-home',
      name: '宿舍水电',
      scope: 'EXPENSE',
      iconKey: 'home',
      colorHex: '#5A7D9A',
      enabled: true,
      builtIn: false
    },
    {
      id: 'cat-allowance',
      name: '生活费',
      scope: 'INCOME',
      iconKey: 'allowance',
      colorHex: '#248A5B',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-sideline',
      name: '兼职助研',
      scope: 'INCOME',
      iconKey: 'sideline',
      colorHex: '#0071E3',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-salary',
      name: '奖学金与补贴',
      scope: 'INCOME',
      iconKey: 'salary',
      colorHex: '#C27A18',
      enabled: true,
      builtIn: true
    },
    {
      id: 'cat-disabled-demo',
      name: '旧版校园卡',
      scope: 'EXPENSE',
      iconKey: 'digital',
      colorHex: '#86868B',
      enabled: false,
      builtIn: false
    }
  ];

  const INITIAL_TAGS = [
    { id: 'tag-campus', name: '校园生活', colorHex: '#0071E3', enabled: true },
    { id: 'tag-workday', name: '工作日', colorHex: '#5A7D9A', enabled: true },
    { id: 'tag-exam', name: '期末备考', colorHex: '#6E59CF', enabled: true },
    { id: 'tag-friends', name: '同学聚餐', colorHex: '#D15B52', enabled: true },
    { id: 'tag-necessary', name: '刚需支出', colorHex: '#248A5B', enabled: true },
    { id: 'tag-commute', name: '通勤出行', colorHex: '#2E8BC0', enabled: true },
    { id: 'tag-weekend', name: '周末放松', colorHex: '#C45A88', enabled: true },
    { id: 'tag-disabled-demo', name: '旧学期归档', colorHex: '#86868B', enabled: false }
  ];

  const INITIAL_SETTINGS = {
    defaultIncomeCategoryId: 'cat-default',
    defaultExpenseCategoryId: 'cat-default'
  };

  // 虚构演示账单（覆盖 2026 年多月及 11 月各周，含 DATE 仅日期记录以验证“未记录时间”展示）
  const INITIAL_BILLS = [
    {
      id: 'bill-101',
      amountCent: 3600,
      type: 'EXPENSE',
      occurredAt: '2026-11-30T12:30:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '二食堂双拼套餐午餐',
      categoryId: 'cat-dining',
      tagIds: ['tag-campus', 'tag-workday'],
      paymentMethod: 'WECHAT',
      note: '与同组同学讨论软件工程界面评审后用餐',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-30T12:42:00',
      updatedAt: '2026-11-30T12:42:00'
    },
    {
      id: 'bill-102',
      amountCent: 400,
      type: 'EXPENSE',
      occurredAt: '2026-11-30T08:45:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '地铁 4 号线早高峰通勤',
      categoryId: 'cat-transit',
      tagIds: ['tag-commute', 'tag-workday'],
      paymentMethod: 'ALIPAY',
      note: '前往校区图书馆',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-30T08:50:00',
      updatedAt: '2026-11-30T08:50:00'
    },
    {
      id: 'bill-103',
      amountCent: 1800,
      type: 'EXPENSE',
      occurredAt: '2026-11-30T00:00:00',
      timePrecision: 'DATE',
      merchantOrPurpose: '美式冰咖啡（补记仅日期）',
      categoryId: 'cat-coffee',
      tagIds: ['tag-campus'],
      paymentMethod: 'WECHAT',
      note: '下午赶文档补记，未记录具体几点',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-30T13:10:00',
      updatedAt: '2026-11-30T13:10:00'
    },
    {
      id: 'bill-104',
      amountCent: 8800,
      type: 'EXPENSE',
      occurredAt: '2026-11-29T19:10:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '校内超市纸巾与洗衣液补货',
      categoryId: 'cat-shopping',
      tagIds: ['tag-campus', 'tag-necessary'],
      paymentMethod: 'ALIPAY',
      note: '宿舍公共日用品采购',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-29T19:20:00',
      updatedAt: '2026-11-29T19:20:00'
    },
    {
      id: 'bill-105',
      amountCent: 32000,
      type: 'INCOME',
      occurredAt: '2026-11-29T17:30:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '课程助教实验批改劳务津贴',
      categoryId: 'cat-sideline',
      tagIds: ['tag-campus'],
      paymentMethod: 'BANK_CARD',
      note: '11 月下半月助教补贴入账',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-29T17:45:00',
      updatedAt: '2026-11-29T17:45:00'
    },
    {
      id: 'bill-106',
      amountCent: 12600,
      type: 'EXPENSE',
      occurredAt: '2026-11-28T18:20:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '周末铜锅涮肉四人AA分摊',
      categoryId: 'cat-dining',
      tagIds: ['tag-friends', 'tag-weekend'],
      paymentMethod: 'WECHAT',
      note: '阶段性开发里程碑小聚',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-28T20:10:00',
      updatedAt: '2026-11-28T20:10:00'
    },
    {
      id: 'bill-107',
      amountCent: 5900,
      type: 'EXPENSE',
      occurredAt: '2026-11-26T14:15:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '《设计模式与重构实践》二手教材',
      categoryId: 'cat-study',
      tagIds: ['tag-exam', 'tag-necessary'],
      paymentMethod: 'ALIPAY',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-26T14:20:00',
      updatedAt: '2026-11-26T14:20:00'
    },
    {
      id: 'bill-108',
      amountCent: 4500,
      type: 'EXPENSE',
      occurredAt: '2026-11-24T20:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '晚场电影票（学生特惠）',
      categoryId: 'cat-fun',
      tagIds: ['tag-weekend'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-24T20:05:00',
      updatedAt: '2026-11-24T20:05:00'
    },
    {
      id: 'bill-109',
      amountCent: 6000,
      type: 'EXPENSE',
      occurredAt: '2026-11-21T00:00:00',
      timePrecision: 'DATE',
      merchantOrPurpose: '宿舍电费分摊充值',
      categoryId: 'cat-home',
      tagIds: ['tag-campus', 'tag-necessary'],
      paymentMethod: 'ALIPAY',
      note: '11 月下旬空调电费预存',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-21T21:00:00',
      updatedAt: '2026-11-21T21:00:00'
    },
    {
      id: 'bill-110',
      amountCent: 2950,
      type: 'EXPENSE',
      occurredAt: '2026-11-18T12:15:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '一食堂轻食鸡胸肉沙拉',
      categoryId: 'cat-dining',
      tagIds: ['tag-campus', 'tag-workday'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-18T12:30:00',
      updatedAt: '2026-11-18T12:30:00'
    },
    {
      id: 'bill-111',
      amountCent: 3400,
      type: 'EXPENSE',
      occurredAt: '2026-11-14T16:40:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '打印店线框图与复习讲义装订',
      categoryId: 'cat-study',
      tagIds: ['tag-exam', 'tag-campus'],
      paymentMethod: 'WECHAT',
      note: '彩色打印 12 页',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-14T16:55:00',
      updatedAt: '2026-11-14T16:55:00'
    },
    {
      id: 'bill-111b',
      amountCent: 3400,
      type: 'INCOME',
      occurredAt: '2026-11-14T18:10:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '课题组资料打印费报销入账',
      categoryId: 'cat-sideline',
      tagIds: ['tag-campus'],
      paymentMethod: 'WECHAT',
      note: '与当日打印支出等额报销（收支相抵持平示例）',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-14T18:15:00',
      updatedAt: '2026-11-14T18:15:00'
    },
    {
      id: 'bill-112',
      amountCent: 15800,
      type: 'EXPENSE',
      occurredAt: '2026-11-11T10:08:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '秋冬季保暖抓绒外套',
      categoryId: 'cat-shopping',
      tagIds: ['tag-necessary'],
      paymentMethod: 'ALIPAY',
      note: '换季添置衣物',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-11T10:15:00',
      updatedAt: '2026-11-11T10:15:00'
    },
    {
      id: 'bill-113',
      amountCent: 2450,
      type: 'EXPENSE',
      occurredAt: '2026-11-06T15:20:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '阳光玫瑰葡萄与酸奶切盒',
      categoryId: 'cat-coffee',
      tagIds: ['tag-campus'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-06T15:25:00',
      updatedAt: '2026-11-06T15:25:00'
    },
    {
      id: 'bill-114',
      amountCent: 220000,
      type: 'INCOME',
      occurredAt: '2026-11-02T09:30:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '11 月家庭生活费转入',
      categoryId: 'cat-allowance',
      tagIds: ['tag-campus'],
      paymentMethod: 'BANK_CARD',
      note: '月初固定生活费',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-02T09:35:00',
      updatedAt: '2026-11-02T09:35:00'
    },
    {
      id: 'bill-115',
      amountCent: 1650,
      type: 'EXPENSE',
      occurredAt: '2026-11-01T08:15:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '豆浆油条与鲜肉小笼早餐',
      categoryId: 'cat-dining',
      tagIds: ['tag-campus'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-11-01T08:25:00',
      updatedAt: '2026-11-01T08:25:00'
    },
    // 10 月账单（用于双日历跨月范围、导航轨月份分隔与趋势联动）
    {
      id: 'bill-116',
      amountCent: 6800,
      type: 'EXPENSE',
      occurredAt: '2026-10-30T18:50:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '烤鱼双人餐分摊',
      categoryId: 'cat-dining',
      tagIds: ['tag-friends'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-10-30T19:10:00',
      updatedAt: '2026-10-30T19:10:00'
    },
    {
      id: 'bill-117',
      amountCent: 3800,
      type: 'EXPENSE',
      occurredAt: '2026-10-28T09:10:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '地铁通勤月度次卡补充',
      categoryId: 'cat-transit',
      tagIds: ['tag-commute'],
      paymentMethod: 'ALIPAY',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-10-28T09:15:00',
      updatedAt: '2026-10-28T09:15:00'
    },
    {
      id: 'bill-118',
      amountCent: 80000,
      type: 'INCOME',
      occurredAt: '2026-10-20T14:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '校级学业优秀单项奖学金',
      categoryId: 'cat-salary',
      tagIds: ['tag-campus'],
      paymentMethod: 'BANK_CARD',
      note: '秋季学期评优发放',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-10-20T14:30:00',
      updatedAt: '2026-10-20T14:30:00'
    },
    {
      id: 'bill-119',
      amountCent: 14200,
      type: 'EXPENSE',
      occurredAt: '2026-10-12T11:20:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '秋季运动会速干运动裤与护腕',
      categoryId: 'cat-shopping',
      tagIds: ['tag-campus'],
      paymentMethod: 'ALIPAY',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-10-12T11:30:00',
      updatedAt: '2026-10-12T11:30:00'
    },
    {
      id: 'bill-120',
      amountCent: 200000,
      type: 'INCOME',
      occurredAt: '2026-10-02T10:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '10 月家庭生活费转入',
      categoryId: 'cat-allowance',
      tagIds: ['tag-campus'],
      paymentMethod: 'BANK_CARD',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-10-02T10:05:00',
      updatedAt: '2026-10-02T10:05:00'
    },
    // 年内 1–9 月代表性账单，支撑全年柱状图、12月迷你趋势与全年热力点阵
    {
      id: 'bill-121',
      amountCent: 96000,
      type: 'EXPENSE',
      occurredAt: '2026-09-05T14:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '新学期专业教材与实验耗材包',
      categoryId: 'cat-study',
      tagIds: ['tag-necessary', 'tag-campus'],
      paymentMethod: 'ALIPAY',
      note: '秋季开学采购',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-09-05T14:20:00',
      updatedAt: '2026-09-05T14:20:00'
    },
    {
      id: 'bill-122',
      amountCent: 220000,
      type: 'INCOME',
      occurredAt: '2026-09-01T09:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '9 月开学生活费',
      categoryId: 'cat-allowance',
      tagIds: ['tag-campus'],
      paymentMethod: 'BANK_CARD',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-09-01T09:10:00',
      updatedAt: '2026-09-01T09:10:00'
    },
    {
      id: 'bill-123',
      amountCent: 54000,
      type: 'EXPENSE',
      occurredAt: '2026-08-18T16:30:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '暑期返校高铁二等座车票',
      categoryId: 'cat-transit',
      tagIds: ['tag-necessary'],
      paymentMethod: 'ALIPAY',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-08-18T16:40:00',
      updatedAt: '2026-08-18T16:40:00'
    },
    {
      id: 'bill-124',
      amountCent: 62000,
      type: 'EXPENSE',
      occurredAt: '2026-07-14T11:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '暑期云端服务器学习实验包与书籍',
      categoryId: 'cat-study',
      tagIds: ['tag-exam'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-07-14T11:10:00',
      updatedAt: '2026-07-14T11:10:00'
    },
    {
      id: 'bill-125',
      amountCent: 78000,
      type: 'EXPENSE',
      occurredAt: '2026-06-20T19:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '六月聚餐与生活采购汇总',
      categoryId: 'cat-dining',
      tagIds: ['tag-friends'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-06-20T19:30:00',
      updatedAt: '2026-06-20T19:30:00'
    },
    {
      id: 'bill-126',
      amountCent: 69000,
      type: 'EXPENSE',
      occurredAt: '2026-05-12T13:15:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '五月日常餐饮与通勤卡',
      categoryId: 'cat-dining',
      tagIds: ['tag-campus'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-05-12T13:20:00',
      updatedAt: '2026-05-12T13:20:00'
    },
    {
      id: 'bill-127',
      amountCent: 51000,
      type: 'EXPENSE',
      occurredAt: '2026-04-09T15:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '春季日用收纳与书桌台灯',
      categoryId: 'cat-shopping',
      tagIds: ['tag-campus'],
      paymentMethod: 'ALIPAY',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-04-09T15:10:00',
      updatedAt: '2026-04-09T15:10:00'
    },
    {
      id: 'bill-128',
      amountCent: 83000,
      type: 'EXPENSE',
      occurredAt: '2026-03-16T10:30:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '春季学期教材及计算机考证报名',
      categoryId: 'cat-study',
      tagIds: ['tag-exam', 'tag-necessary'],
      paymentMethod: 'ALIPAY',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-03-16T10:45:00',
      updatedAt: '2026-03-16T10:45:00'
    },
    {
      id: 'bill-129',
      amountCent: 46000,
      type: 'EXPENSE',
      occurredAt: '2026-02-22T18:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '寒假返程车票',
      categoryId: 'cat-transit',
      tagIds: ['tag-commute'],
      paymentMethod: 'ALIPAY',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-02-22T18:10:00',
      updatedAt: '2026-02-22T18:10:00'
    },
    {
      id: 'bill-130',
      amountCent: 58000,
      type: 'EXPENSE',
      occurredAt: '2026-01-15T12:00:00',
      timePrecision: 'SECOND',
      merchantOrPurpose: '寒假前聚餐与车站简餐',
      categoryId: 'cat-dining',
      tagIds: ['tag-friends'],
      paymentMethod: 'WECHAT',
      note: '',
      source: 'MANUAL',
      importBatchId: null,
      createdAt: '2026-01-15T12:30:00',
      updatedAt: '2026-01-15T12:30:00'
    }
  ];

  // 虚构导入 CSV 演示样本（覆盖一致、AI 补全、采用原分类、分类冲突、双方未知、疑似重复、无效行）
  const DEMO_IMPORT_SAMPLES = {
    ALIPAY: {
      fileName: 'alipay_demo_2026_11.csv',
      sizeText: '2.8 KB',
      platform: 'ALIPAY',
      csvText: [
        '交易时间,收/支,金额,商品说明,交易分类,备注,支付方式',
        '2026-11-30 12:30:00,支出,36.00,二食堂双拼套餐午餐,餐饮,疑似与已记账单重复,支付宝',
        '2026-11-28 11:20:00,支出,26.50,校东门牛肉汤面,餐饮,与AI一致自动采用,支付宝',
        '2026-11-27 16:05:00,支出,42.00,算法导论习题精解讲义,日用购物,原分类与AI建议冲突,支付宝',
        '2026-11-27 09:15:00,支出,15.00,生椰拿铁热饮,,无原分类由AI自动补全,支付宝',
        '2026-11-25 19:40:00,支出,66.00,宿舍插线板与收纳盒,日用购物,原分类有效且AI无判断,支付宝',
        '2026-11-23 14:10:00,支出,35.00,星澜综合商户消费,,原分类与AI均无法判断需决策,支付宝',
        '2026-11-22 21:00:00,收入,180.00,校内问卷整理兼职报酬,兼职助研,收入正常行,支付宝',
        '2026-12-08 10:00:00,支出,19.90,未来日期异常测试行,餐饮,日期晚于今天判为无效,支付宝',
        '2026-11-20 15:00:00,支出,0.00,交易关闭零元异常单,餐饮,零金额判为无效,支付宝'
      ].join('\n')
    },
    WECHAT: {
      fileName: 'wechat_demo_2026_11.csv',
      sizeText: '2.4 KB',
      platform: 'WECHAT',
      csvText: [
        '交易时间,收/支,金额,商品说明,交易分类,备注,支付方式',
        '2026-11-29 08:20:00,支出,8.50,全家便利店三明治早餐,餐饮,正常有效行,微信',
        '2026-11-28 17:40:00,支出,4.00,地铁通勤乘车码,,无原分类AI识别交通,微信',
        '2026-11-26 20:15:00,支出,52.00,考研英语真题黄皮书,休闲娱乐,原分类与AI冲突演示,微信',
        '2026-11-25 13:00:00,支出,28.00,未知代收服务站订单,,双方均未知待决策,微信',
        '2026-11-30 08:45:00,支出,4.00,地铁 4 号线早高峰通勤,交通,与现有记录疑似重复,微信',
        '2026-11-19 11:00:00,支出,-12.00,负数格式异常记录,餐饮,无效金额演示,微信'
      ].join('\n')
    }
  };

  // 演示状态切换器配置
  const DEMO_STATES = [
    { id: 'normal', label: '正常', tone: 'ok', desc: '完整虚构账本数据与标准交互' },
    { id: 'empty', label: '空数据', tone: 'warn', desc: '当前账本无账单，展示“记一笔”空态' },
    { id: 'filter_empty', label: '筛选无结果', tone: 'warn', desc: '账单详细页激活无匹配筛选条件' },
    { id: 'loading', label: '加载中', tone: 'warn', desc: '展示非阻塞骨架加载状态，可随时退出' },
    { id: 'save_failed', label: '保存失败', tone: 'err', desc: '模拟写入异常，保留全部输入并提示重试' },
    { id: 'ai_unavailable', label: 'AI 不可用', tone: 'warn', desc: '顶部解析与导入 AI 自动降级为普通流程' },
    { id: 'import_conflict', label: '导入冲突', tone: 'warn', desc: '直达导入第 3 步，演示 AI 冲突与批量决策' },
    { id: 'import_failed', label: '导入失败', tone: 'err', desc: '模拟导入提交失败，不产生部分账单' }
  ];

  function cloneInitialData() {
    return {
      categories: JSON.parse(JSON.stringify(INITIAL_CATEGORIES)),
      tags: JSON.parse(JSON.stringify(INITIAL_TAGS)),
      bills: JSON.parse(JSON.stringify(INITIAL_BILLS)),
      settings: JSON.parse(JSON.stringify(INITIAL_SETTINGS)),
      importBatches: []
    };
  }

  window.StarFlow.MockData = {
    DEMO_TODAY,
    DEMO_NOW_TIME,
    PAYMENT_METHODS,
    DEMO_IMPORT_SAMPLES,
    DEMO_STATES,
    cloneInitialData
  };
})();
