/* ==========================================================================
   内联 SVG 图标库（零外部图标库依赖）
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};

  const SVG_ATTR = 'width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';

  const ICONS = {
    plusCircle: `<svg ${SVG_ATTR}><circle cx="12" cy="12" r="9"/><path d="M12 8v8M8 12h8"/></svg>`,
    listDetail: `<svg ${SVG_ATTR}><path d="M8 6h12M8 12h12M8 18h12"/><circle cx="4.5" cy="6" r="1"/><circle cx="4.5" cy="12" r="1"/><circle cx="4.5" cy="18" r="1"/></svg>`,
    uploadTray: `<svg ${SVG_ATTR}><path d="M12 16V4m0 0-4 4m4-4 4 4"/><path d="M4 16v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>`,
    sparkles: `<svg ${SVG_ATTR}><path d="m12 3 1.9 4.6L18.5 9.5l-4.6 1.9L12 16l-1.9-4.6L5.5 9.5l4.6-1.9L12 3Z"/><path d="M19 16l.8 2 2 .8-2 .8-.8 2-.8-2-2-.8 2-.8.8-2Z"/></svg>`,
    sidebarCollapse: `<svg ${SVG_ATTR}><rect x="3" y="4" width="18" height="16" rx="2.5"/><path d="M9 4v16M15 10l-2 2 2 2"/></svg>`,
    sidebarExpand: `<svg ${SVG_ATTR}><rect x="3" y="4" width="18" height="16" rx="2.5"/><path d="M9 4v16M13 10l2 2-2 2"/></svg>`,
    calendar: `<svg ${SVG_ATTR}><rect x="3.5" y="5" width="17" height="15.5" rx="2.5"/><path d="M8 3.5v3M16 3.5v3M3.5 9.5h17"/></svg>`,
    clock: `<svg ${SVG_ATTR}><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5v5l3.2 2"/></svg>`,
    search: `<svg ${SVG_ATTR}><circle cx="11" cy="11" r="7"/><path d="m20 20-3.8-3.8"/></svg>`,
    edit: `<svg ${SVG_ATTR}><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4 12.5-12.5Z"/></svg>`,
    trash: `<svg ${SVG_ATTR}><path d="M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4.5A1.5 1.5 0 0 1 10.5 3h3A1.5 1.5 0 0 1 15 4.5V7"/></svg>`,
    settings: `<svg ${SVG_ATTR}><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3h.1a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8v.1a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1Z"/></svg>`,
    info: `<svg ${SVG_ATTR}><circle cx="12" cy="12" r="9"/><path d="M12 16v-4M12 8h.01"/></svg>`,
    alert: `<svg ${SVG_ATTR}><path d="m10.3 3.9-7.5 13A2 2 0 0 0 4.5 20h15a2 2 0 0 0 1.7-3.1l-7.5-13a2 2 0 0 0-3.4 0Z"/><path d="M12 9v4M12 16.5h.01"/></svg>`,
    check: `<svg ${SVG_ATTR}><path d="m5 12.5 4.5 4.5L19 7.5"/></svg>`,
    close: `<svg ${SVG_ATTR}><path d="M6 6l12 12M18 6 6 18"/></svg>`,
    chevronDown: `<svg ${SVG_ATTR}><path d="m6 9 6 6 6-6"/></svg>`,
    chevronLeft: `<svg ${SVG_ATTR}><path d="m15 18-6-6 6-6"/></svg>`,
    chevronRight: `<svg ${SVG_ATTR}><path d="m9 18 6-6-6-6"/></svg>`,

    /* 分类语义图标（纯内联 SVG） */
    utensils: `<svg ${SVG_ATTR}><path d="M4 3v7a3 3 0 0 0 6 0V3M7 3v18M15 3v18M15 3c3 0 5 2.5 5 6v3h-5"/></svg>`,
    subway: `<svg ${SVG_ATTR}><rect x="5" y="3" width="14" height="15" rx="3"/><path d="M5 11h14M8.5 15h.01M15.5 15h.01M8 18l-2 3M16 18l2 3"/></svg>`,
    bag: `<svg ${SVG_ATTR}><path d="M6 7h12l1 13H5L6 7Z"/><path d="M9 7a3 3 0 0 1 6 0"/></svg>`,
    book: `<svg ${SVG_ATTR}><path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H19v17H6.5A2.5 2.5 0 0 0 4 22V5.5Z"/><path d="M6.5 17H19"/></svg>`,
    film: `<svg ${SVG_ATTR}><rect x="3" y="5" width="18" height="14" rx="2.5"/><path d="m10 9.5 5 2.5-5 2.5v-5Z"/></svg>`,
    home: `<svg ${SVG_ATTR}><path d="m3 10.5 9-7.5 9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1v-9.5Z"/></svg>`,
    medical: `<svg ${SVG_ATTR}><rect x="4" y="5" width="16" height="15" rx="2.5"/><path d="M9 5V3.5h6V5M12 9.5v6M9 12.5h6"/></svg>`,
    coffee: `<svg ${SVG_ATTR}><path d="M4 8h12v6a5 5 0 0 1-5 5H9a5 5 0 0 1-5-5V8Z"/><path d="M16 9h2a2.5 2.5 0 0 1 0 5h-2M7 4v2M11 4v2"/></svg>`,
    digital: `<svg ${SVG_ATTR}><rect x="4" y="4" width="16" height="12" rx="2"/><path d="M8 20h8M12 16v4"/></svg>`,
    salary: `<svg ${SVG_ATTR}><rect x="3" y="6" width="18" height="12" rx="2.5"/><circle cx="12" cy="12" r="2.5"/><path d="M7 12h.01M17 12h.01"/></svg>`,
    allowance: `<svg ${SVG_ATTR}><path d="M12 3v18M16.5 7.5c0-1.7-2-3-4.5-3s-4.5 1.3-4.5 3 2 2.5 4.5 3 4.5 1.3 4.5 3-2 3-4.5 3-4.5-1.3-4.5-3"/></svg>`,
    sideline: `<svg ${SVG_ATTR}><path d="M3 17l6-6 4 4 8-8"/><path d="M15 7h6v6"/></svg>`,
    gift: `<svg ${SVG_ATTR}><rect x="3" y="8" width="18" height="4" rx="1"/><path d="M12 8v13M5 12v8a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-8"/><path d="M12 8H8.5a2.5 2.5 0 1 1 0-5C11 3 12 8 12 8Zm0 0h3.5a2.5 2.5 0 1 0 0-5C13 3 12 8 12 8Z"/></svg>`,
    inbox: `<svg ${SVG_ATTR}><path d="M4 13h4l2 3h4l2-3h4"/><path d="M5.5 5h13L21 13v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-5L5.5 5Z"/></svg>`
  };

  const CATEGORY_ICON_KEYS = [
    { key: 'utensils', label: '餐饮' },
    { key: 'coffee', label: '饮品' },
    { key: 'subway', label: '交通' },
    { key: 'bag', label: '购物' },
    { key: 'book', label: '学习' },
    { key: 'film', label: '娱乐' },
    { key: 'home', label: '居家' },
    { key: 'digital', label: '数码' },
    { key: 'medical', label: '医疗' },
    { key: 'salary', label: '薪资' },
    { key: 'allowance', label: '生活费' },
    { key: 'sideline', label: '兼职' },
    { key: 'gift', label: '礼金' },
    { key: 'inbox', label: '通用' }
  ];

  const PALETTE_COLORS = [
    '#0071E3', '#D15B52', '#248A5B', '#C27A18',
    '#6E59CF', '#2E8BC0', '#B97559', '#5A7D9A',
    '#C45A88', '#777777'
  ];

  function icon(name) {
    return ICONS[name] || ICONS.inbox;
  }

  window.StarFlow.Icons = {
    icon,
    ICONS,
    CATEGORY_ICON_KEYS,
    PALETTE_COLORS
  };
})();
