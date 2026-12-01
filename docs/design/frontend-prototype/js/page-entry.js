/* ==========================================================================
   星记 StarFlow — “记一笔”页面（内容区双栏：独立滚动中央表单 + sticky 右侧上下文栏 + 标题区 AI 输入）
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};
  const { icon } = window.StarFlow.Icons;
  const { DEMO_TODAY, DEMO_NOW_TIME, PAYMENT_METHODS } = window.StarFlow.MockData;
  const Domain = window.StarFlow.Domain;
  const Components = window.StarFlow.Components;

  let catSelectorInst = null;
  let tagInputInst = null;
  let expandedRecentBillId = null;
  let aiDraftText = '';

  function createEmptyEntryForm(defaultExpenseCatId) {
    return {
      type: 'EXPENSE',
      amountText: '',
      purpose: '',
      categoryId: 'cat-dining' || defaultExpenseCatId,
      date: DEMO_TODAY,
      time: null, // null 表示“仅日期”（DATE 精度）
      tagIds: [],
      paymentMethod: 'WECHAT',
      note: ''
    };
  }

  function formatCurrentDemoClock() {
    const now = new Date();
    const hh = String(now.getHours()).padStart(2, '0');
    const mm = String(now.getMinutes()).padStart(2, '0');
    return `${hh}:${mm}` || DEMO_NOW_TIME;
  }

  function hasMeaningfulFormInput(form) {
    return Boolean(
      String(form.amountText || '').trim() ||
      String(form.purpose || '').trim() ||
      String(form.note || '').trim() ||
      (form.tagIds && form.tagIds.length > 0) ||
      form.time !== null
    );
  }

  function renderEntryPage(preserveScroll = true) {
    const app = window.StarFlow.App;
    const pageEl = document.getElementById('pageEntry');
    if (!pageEl) return;

    const prevFormScrollEl = document.getElementById('entryFormScroll');
    const prevScrollTop = preserveScroll && prevFormScrollEl ? prevFormScrollEl.scrollTop : 0;

    const form = app.state.entryForm;
    const errors = app.state.entryErrors || {};
    const aiUnavailable = app.state.demoState === 'ai_unavailable';

    if (catSelectorInst) {
      catSelectorInst.destroy();
      catSelectorInst = null;
    }
    if (tagInputInst) {
      tagInputInst.destroy();
      tagInputInst = null;
    }

    const statusInfo = getStatusPillMeta(app.state.entryStatus);

    pageEl.innerHTML = `
      <div class="entry-two-col-layout">
        <!-- 左栏：标题 + AI 自然语言输入 + 独立滚动中央表单 + 底部保存操作栏 -->
        <div class="entry-main-col">
          <div class="entry-header-zone">
            <div class="page-header">
              <div>
                <h1 id="entryPageTitle" class="page-title">记一笔</h1>
                <p class="page-subtitle">先填金额与用途，再选分类、日期与可选时间。</p>
              </div>
              ${app.state.savedDraft ? `
                <button type="button" class="btn btn-sm btn-soft" id="btnRestoreSavedDraft">恢复已存草稿 (${Domain.escapeHtml(app.state.savedDraft.savedTime)})</button>
              ` : ''}
            </div>

            <!-- 记一笔标题区 AI 自然语言输入（只出现在记一笔页标题下方） -->
            <div class="entry-ai-box-wrap" id="entryAiWrap">
              <div class="entry-ai-bar">
                <span class="ai-strip-icon" aria-hidden="true">✦</span>
                <input
                  type="text"
                  id="entryAiInput"
                  class="ai-strip-input"
                  placeholder="${aiUnavailable ? '自然语言解析当前不可用，请直接使用下方记一笔表单' : '用一句话记一笔，例如“午餐 36 元，微信支付”'}"
                  value="${Domain.escapeHtml(aiDraftText)}"
                  autocomplete="off"
                  aria-label="自然语言记账输入"
                />
                <div class="ai-quick-samples" aria-label="快速演示语句">
                  <button type="button" class="ai-sample-chip" data-sample="和同学吃午饭 36 元，12:20 微信支付 #校园生活">示例：完整语句</button>
                  <button type="button" class="ai-sample-chip" data-sample="买专业书 58.5 元">示例：含待确认项</button>
                </div>
                <button type="button" id="entryAiParseBtn" class="btn btn-primary btn-sm">解析</button>
              </div>
              <div class="entry-ai-subbar">
                <span class="ai-demo-tag ${aiUnavailable ? 'unavailable' : ''}">
                  ${aiUnavailable ? 'AI 分析暂不可用 · 交互演示，当前未接入真实模型' : '交互演示，当前未接入真实模型'}
                </span>
                <span>确认解析结果后可一键填入下方表单并继续修改</span>
              </div>

              <!-- 从输入框下方展开的两列解析结果面板（左边界与输入框对齐） -->
              <div id="entryAiResultPanel" class="ai-result-panel hidden" role="region" aria-label="自然语言解析结果"></div>
            </div>
          </div>

          <!-- 中央表单独立滚动区 -->
          <div class="entry-form-scroll" id="entryFormScroll">
            ${errors.banner ? `
              <div class="inline-banner error" style="margin-bottom:14px;" role="alert">
                <span>${icon('alert')} ${Domain.escapeHtml(errors.banner)}</span>
              </div>
            ` : ''}

            <div class="surface-card entry-form-card">
              <!-- 1. 支出 / 收入分段选择器 -->
              <div class="form-section-row">
                <div class="field-label-bar">
                  <span class="field-label">收支类型</span>
                  <span style="font-size:12px;color:var(--text-tertiary);">支持左右方向键切换</span>
                </div>
                <div class="segmented-control" id="entryTypeSeg" role="radiogroup" aria-label="收支类型" style="width:fit-content;">
                  <button
                    type="button"
                    role="radio"
                    aria-checked="${form.type === 'EXPENSE'}"
                    class="seg-btn seg-expense ${form.type === 'EXPENSE' ? 'active' : ''}"
                    data-bill-type="EXPENSE"
                  >支出</button>
                  <button
                    type="button"
                    role="radio"
                    aria-checked="${form.type === 'INCOME'}"
                    class="seg-btn seg-income ${form.type === 'INCOME' ? 'active' : ''}"
                    data-bill-type="INCOME"
                  >收入</button>
                </div>
              </div>

              <!-- 2. 金额 -->
              <div class="form-section-row">
                <label class="field-label" for="entryAmountInput">金额</label>
                <div class="amount-box ${form.type === 'EXPENSE' ? 'expense-tone' : 'income-tone'} ${errors.amount ? 'input-error' : ''}">
                  <span class="currency-symbol">¥</span>
                  <input
                    id="entryAmountInput"
                    type="text"
                    inputmode="decimal"
                    class="amount-input"
                    placeholder="0.00"
                    value="${Domain.escapeHtml(form.amountText)}"
                    autocomplete="off"
                  />
                </div>
                <div id="entryAmountError" class="field-error-msg ${errors.amount ? '' : 'hidden'}">${Domain.escapeHtml(errors.amount || '')}</div>
              </div>

              <!-- 3. 用途 -->
              <div class="form-section-row">
                <label class="field-label" for="entryPurposeInput">用途 / 商户说明</label>
                <input
                  id="entryPurposeInput"
                  type="text"
                  class="text-input ${errors.purpose ? 'input-error' : ''}"
                  maxlength="100"
                  placeholder="例如：二食堂午餐、地铁 4 号线、兼职劳务补贴…"
                  value="${Domain.escapeHtml(form.purpose)}"
                  autocomplete="off"
                />
                <div id="entryPurposeError" class="field-error-msg ${errors.purpose ? '' : 'hidden'}">${Domain.escapeHtml(errors.purpose || '')}</div>
              </div>

              <!-- 4. 分类（标签式输入框下拉 + 管理入口） -->
              <div class="form-section-row">
                <div class="field-label-bar">
                  <span class="field-label">分类</span>
                  <button type="button" class="link-btn" id="btnOpenCatManager">管理分类与标签</button>
                </div>
                <div id="entryCatSelectorMount"></div>
                ${errors.category ? `<div class="field-error-msg">${Domain.escapeHtml(errors.category)}</div>` : ''}
              </div>

              <!-- 5. 日期 & 6. 可选时间 -->
              <div class="form-row-2col">
                <div class="form-section-row">
                  <span class="field-label">发生日期</span>
                  <button type="button" class="picker-trigger" id="entryDateBtn" aria-haspopup="dialog">
                    <span>${Domain.formatChineseDate(form.date)} · ${Domain.getRelativeDayLabel(form.date)}</span>
                    <span style="color:var(--text-secondary);display:inline-flex;">${icon('calendar')}</span>
                  </button>
                  ${errors.date ? `<div class="field-error-msg">${Domain.escapeHtml(errors.date)}</div>` : ''}
                </div>

                <div class="form-section-row">
                  <div class="field-label-bar">
                    <span class="field-label">具体时间<span class="field-optional">（可选）</span></span>
                    ${form.time ? `<button type="button" class="link-btn" id="btnQuickClearTime" style="padding:0 6px;min-height:22px;font-size:12px;">清除为仅日期</button>` : ''}
                  </div>
                  <button type="button" class="picker-trigger ${form.time ? '' : 'picker-trigger-muted'}" id="entryTimeBtn" aria-haspopup="dialog">
                    <span>${form.time ? form.time : '仅日期'}</span>
                    <span style="color:var(--text-secondary);display:inline-flex;">${icon('clock')}</span>
                  </button>
                  <div class="field-hint-msg">${form.time ? '将精确记录至发生分钟' : '仅记录日期，不显示具体时间（列表显示“未记录时间”）'}</div>
                </div>
              </div>

              <!-- 7. 标签（统一组件 + 管理入口） -->
              <div class="form-section-row">
                <div class="field-label-bar">
                  <span class="field-label">标签<span class="field-optional">（可选，最多 10 个）</span></span>
                  <button type="button" class="link-btn" id="btnOpenTagManager">管理标签</button>
                </div>
                <div id="entryTagInputMount"></div>
              </div>

              <!-- 8. 支付方式 -->
              <div class="form-section-row">
                <span class="field-label">支付方式<span class="field-optional">（可选）</span></span>
                <div style="display:flex;flex-wrap:wrap;gap:8px;" id="entryPayMethods" role="radiogroup" aria-label="支付方式">
                  ${PAYMENT_METHODS.map((pm) => {
                    const active = form.paymentMethod === pm.value;
                    return `
                      <button
                        type="button"
                        role="radio"
                        aria-checked="${active}"
                        class="btn btn-sm ${active ? 'btn-soft' : ''}"
                        data-pay-val="${pm.value}"
                      >${Domain.escapeHtml(pm.label)}</button>
                    `;
                  }).join('')}
                </div>
              </div>

              <!-- 9. 备注 -->
              <div class="form-section-row">
                <div class="field-label-bar">
                  <label class="field-label" for="entryNoteInput">备注<span class="field-optional">（可选）</span></label>
                  <span class="num" id="entryNoteCount" style="font-size:11.5px;color:var(--text-tertiary);">${(form.note || '').length} / 500</span>
                </div>
                <textarea
                  id="entryNoteInput"
                  class="textarea-input"
                  maxlength="500"
                  placeholder="补充同行人、分摊明细或报销说明…"
                >${Domain.escapeHtml(form.note || '')}</textarea>
              </div>
            </div>
          </div>

          <!-- 底部保存操作栏（只属于中央表单，不横跨右侧栏） -->
          <div class="entry-bottom-bar">
            <div id="entryStatusPill" class="draft-status-pill ${statusInfo.cls}" role="status">
              <span>${statusInfo.dot}</span>
              <span>${Domain.escapeHtml(statusInfo.text)}</span>
            </div>
            <div class="entry-bottom-actions">
              <button type="button" class="btn" id="btnSaveDraft">存为草稿</button>
              <button type="button" class="btn btn-primary" id="btnSaveBill">保存账单</button>
            </div>
          </div>
        </div>

        <!-- 右栏：主内容区双栏的一部分，sticky 对齐页面内容顶部，不贴窗口边缘、不拉满全高 -->
        <aside id="entryContextRail" class="entry-context-rail" aria-label="记一笔财务概览与最近账单"></aside>
      </div>
    `;

    mountFormSubComponents();
    bindEntryAiEvents();
    bindEntryFormEvents();
    renderContextRail();

    const nextFormScrollEl = document.getElementById('entryFormScroll');
    if (nextFormScrollEl && prevScrollTop > 0) {
      nextFormScrollEl.scrollTop = prevScrollTop;
    }
  }

  function getStatusPillMeta(statusObj) {
    if (!statusObj || statusObj.kind === 'unsaved') {
      return { cls: 'unsaved', dot: '○', text: '未保存草稿' };
    }
    if (statusObj.kind === 'draft-saved') {
      return { cls: 'draft-saved', dot: '●', text: `草稿已保存 · ${statusObj.time}` };
    }
    if (statusObj.kind === 'bill-saved') {
      return { cls: 'bill-saved', dot: '●', text: `最近保存成功 · ${statusObj.time}` };
    }
    if (statusObj.kind === 'save-failed') {
      return { cls: 'save-failed', dot: '●', text: '保存失败 · 请重试' };
    }
    return { cls: 'unsaved', dot: '○', text: '未保存草稿' };
  }

  function markFormChanged() {
    const app = window.StarFlow.App;
    app.state.entryDirty = hasMeaningfulFormInput(app.state.entryForm);
    app.state.entryStatus = { kind: 'unsaved' };
    const pill = document.getElementById('entryStatusPill');
    if (pill) {
      pill.className = 'draft-status-pill unsaved';
      pill.innerHTML = `<span>○</span><span>未保存草稿</span>`;
    }
  }

  /* ==========================================================================
     记一笔标题区 AI 自然语言输入与两列解析结果面板
     ========================================================================== */

  function bindEntryAiEvents() {
    const app = window.StarFlow.App;
    const aiInput = document.getElementById('entryAiInput');
    const parseBtn = document.getElementById('entryAiParseBtn');
    const aiWrap = document.getElementById('entryAiWrap');
    if (!aiInput || !parseBtn || !aiWrap) return;

    let composing = false;
    aiInput.addEventListener('compositionstart', () => { composing = true; });
    aiInput.addEventListener('compositionend', () => {
      composing = false;
      aiDraftText = aiInput.value;
    });
    aiInput.addEventListener('input', () => {
      aiDraftText = aiInput.value;
    });

    const runParse = () => {
      if (app.state.demoState === 'ai_unavailable') {
        renderEntryAiUnavailablePanel();
        return;
      }
      const text = aiInput.value.trim();
      aiDraftText = aiInput.value;
      if (!text) {
        app.showToast('请先输入一句话描述账单，或点击右侧“示例”快速体验');
        aiInput.focus();
        return;
      }
      const candidate = Domain.parseNaturalLanguageDemo(
        text,
        app.state.data.categories,
        app.state.data.tags
      );
      app.state.aiParsedCandidate = candidate;
      renderEntryAiCandidatePanel(candidate);
    };

    parseBtn.onclick = runParse;
    aiInput.addEventListener('keydown', (e) => {
      if (e.key === 'Enter' && !composing && !e.isComposing && e.keyCode !== 229) {
        e.preventDefault();
        runParse();
      }
    });

    aiWrap.querySelectorAll('.ai-sample-chip[data-sample]').forEach((chip) => {
      chip.onclick = () => {
        if (app.state.demoState === 'ai_unavailable') {
          renderEntryAiUnavailablePanel();
          return;
        }
        aiInput.value = chip.dataset.sample;
        aiDraftText = aiInput.value;
        runParse();
      };
    });
  }

  function renderEntryAiUnavailablePanel() {
    const panel = document.getElementById('entryAiResultPanel');
    if (!panel) return;
    panel.innerHTML = `
      <div class="inline-banner warn">
        <span>${icon('alert')} <strong>AI 分析暂不可用</strong>：交互演示，当前未接入真实模型，不伪造解析结果。请直接在下方表单手动录入。</span>
        <button type="button" class="btn btn-sm" id="btnEntryAiUnavailClose">关闭</button>
      </div>
    `;
    panel.classList.remove('hidden');
    panel.querySelector('#btnEntryAiUnavailClose').onclick = () => closeEntryAiPanel(true);
  }

  function renderEntryAiCandidatePanel(cand) {
    const app = window.StarFlow.App;
    const panel = document.getElementById('entryAiResultPanel');
    if (!panel || !cand) return;

    const renderVal = (valHtml, isUncertain) =>
      isUncertain
        ? `<div class="ai-field-val uncertain">待确认</div>`
        : `<div class="ai-field-val">${valHtml}</div>`;

    const payText = cand.paymentMethod ? Domain.getPaymentLabel(cand.paymentMethod, PAYMENT_METHODS) : null;
    const tagText = cand.tags && cand.tags.length > 0
      ? cand.tags.map((t) => Domain.escapeHtml(t.name)).join('、')
      : null;

    // 严格按规格：两列字段（类型/金额、用途/日期、时间/分类、标签/支付方式），不使用 4 列小卡片
    panel.innerHTML = `
      <div class="ai-result-header">
        <div class="ai-result-notice">
          <span style="color:var(--brand);display:inline-flex;">${icon('sparkles')}</span>
          <span><strong>交互演示，当前未接入真实模型</strong> · 本地规则提取候选，确认后填入表单</span>
        </div>
      </div>

      <div class="ai-result-grid-2col">
        <div class="ai-field-row">
          <div class="ai-field-label">类型</div>
          ${renderVal(cand.type === 'INCOME' ? '收入' : '支出', !cand.type)}
        </div>
        <div class="ai-field-row">
          <div class="ai-field-label">金额</div>
          ${renderVal(cand.amountCent ? Domain.formatYuan(cand.amountCent) : '', !cand.amountCent)}
        </div>
        <div class="ai-field-row">
          <div class="ai-field-label">用途</div>
          ${renderVal(Domain.escapeHtml(cand.purpose || ''), !cand.purpose)}
        </div>
        <div class="ai-field-row">
          <div class="ai-field-label">日期</div>
          ${renderVal(cand.date ? cand.date : '', !cand.date)}
        </div>
        <div class="ai-field-row">
          <div class="ai-field-label">时间</div>
          ${renderVal(cand.time ? `${cand.time}${cand.timeApproximate ? '（待核对）' : ''}` : '', !cand.time)}
        </div>
        <div class="ai-field-row">
          <div class="ai-field-label">分类</div>
          ${renderVal(cand.category ? Domain.escapeHtml(cand.category.name) : '', !cand.category)}
        </div>
        <div class="ai-field-row">
          <div class="ai-field-label">标签</div>
          ${renderVal(tagText || '', !tagText)}
        </div>
        <div class="ai-field-row">
          <div class="ai-field-label">支付方式</div>
          ${renderVal(Domain.escapeHtml(payText || ''), !payText)}
        </div>
      </div>

      <div class="ai-result-actions">
        <button type="button" class="btn btn-primary btn-sm" id="btnAiFillForm">填入表单</button>
        <button type="button" class="btn btn-sm" id="btnAiCancelPanel">取消</button>
      </div>
    `;

    panel.classList.remove('hidden');

    panel.querySelector('#btnAiCancelPanel').onclick = () => {
      closeEntryAiPanel(true);
    };

    panel.querySelector('#btnAiFillForm').onclick = () => {
      const f = app.state.entryForm;
      if (cand.type) f.type = cand.type;
      if (cand.amountCent) f.amountText = Domain.centToInputString(cand.amountCent);
      if (cand.purpose) f.purpose = cand.purpose;
      if (cand.date) f.date = cand.date;
      f.time = cand.time || null;
      f.categoryId = cand.category ? cand.category.id : null;
      f.tagIds = cand.tags ? cand.tags.map((t) => t.id) : [];
      f.paymentMethod = cand.paymentMethod || '';

      app.state.entryDirty = true;
      app.state.entryErrors = {};
      app.state.entryStatus = { kind: 'unsaved' };
      closeEntryAiPanel(false);
      renderEntryPage(true);
      app.showToast('已填入“记一笔”表单，可继续修改后保存账单');
    };
  }

  function isEntryAiPanelOpen() {
    const panel = document.getElementById('entryAiResultPanel');
    return Boolean(panel && !panel.classList.contains('hidden'));
  }

  function closeEntryAiPanel(restoreFocus = false) {
    const panel = document.getElementById('entryAiResultPanel');
    if (panel) {
      panel.classList.add('hidden');
      panel.innerHTML = '';
    }
    if (restoreFocus) {
      document.getElementById('entryAiInput')?.focus();
    }
  }

  document.addEventListener('mousedown', (e) => {
    if (!isEntryAiPanelOpen()) return;
    const aiWrap = document.getElementById('entryAiWrap');
    if (aiWrap && !aiWrap.contains(e.target)) {
      closeEntryAiPanel(false);
    }
  });

  function mountFormSubComponents() {
    const app = window.StarFlow.App;
    const form = app.state.entryForm;

    const catMount = document.getElementById('entryCatSelectorMount');
    if (catMount) {
      catSelectorInst = Components.mountCategorySelector(catMount, {
        getBillType: () => app.state.entryForm.type,
        multiple: false,
        allowCreate: true,
        initialSelectedIds: form.categoryId ? [form.categoryId] : [],
        onChange(catId) {
          form.categoryId = catId;
          if (app.state.entryErrors?.category) {
            delete app.state.entryErrors.category;
          }
          markFormChanged();
        }
      });
    }

    const tagMount = document.getElementById('entryTagInputMount');
    if (tagMount) {
      tagInputInst = Components.mountTagInput(tagMount, {
        initialTagIds: form.tagIds || [],
        allowCreate: true,
        maxTags: 10,
        onChange(nextTags) {
          form.tagIds = nextTags;
          markFormChanged();
        }
      });
    }
  }

  function bindEntryFormEvents() {
    const app = window.StarFlow.App;
    const form = app.state.entryForm;
    const pageEl = document.getElementById('pageEntry');

    // 切换支出 / 收入（含左右方向键支持；分类不兼容时清空并使用页面顶部轻提示，不使用字段旁提示框）
    const typeBtns = Array.from(pageEl.querySelectorAll('#entryTypeSeg .seg-btn'));
    const switchBillType = (newType) => {
      if (form.type === newType) return;
      form.type = newType;

      let resetCat = false;
      if (form.categoryId) {
        const curCat = app.state.data.categories.find((c) => c.id === form.categoryId);
        if (!curCat || !Domain.isCategoryCompatible(curCat, newType)) {
          form.categoryId = null;
          resetCat = true;
        }
      }
      markFormChanged();
      renderEntryPage(true);
      if (resetCat) {
        app.showToast('分类已重置，请重新选择');
      }
    };

    typeBtns.forEach((btn, idx) => {
      btn.onclick = () => switchBillType(btn.dataset.billType);
      btn.addEventListener('keydown', (e) => {
        if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
          e.preventDefault();
          const nextBtn = typeBtns[(idx + 1) % typeBtns.length];
          switchBillType(nextBtn.dataset.billType);
          document.querySelector(`#entryTypeSeg [data-bill-type="${nextBtn.dataset.billType}"]`)?.focus();
        }
      });
    });

    const restoreDraftBtn = pageEl.querySelector('#btnRestoreSavedDraft');
    if (restoreDraftBtn) {
      restoreDraftBtn.onclick = () => {
        if (!app.state.savedDraft) return;
        app.state.entryForm = JSON.parse(JSON.stringify(app.state.savedDraft.form));
        app.state.entryErrors = {};
        app.state.entryStatus = { kind: 'draft-saved', time: app.state.savedDraft.savedTime };
        renderEntryPage(false);
        app.showToast('已恢复保存的记账草稿');
      };
    }

    // 金额实时校验但保留原输入；聚焦金额输入框时确保 AI 展开面板已收起，不遮挡金额控件
    const amtInput = pageEl.querySelector('#entryAmountInput');
    const amtErr = pageEl.querySelector('#entryAmountError');
    amtInput.addEventListener('focus', () => {
      if (isEntryAiPanelOpen()) closeEntryAiPanel(false);
    });
    amtInput.addEventListener('input', () => {
      form.amountText = amtInput.value;
      markFormChanged();
      const raw = amtInput.value.trim();
      if (!raw) {
        amtInput.closest('.amount-box').classList.remove('input-error');
        amtErr.classList.add('hidden');
        return;
      }
      const res = Domain.parseAmountToCent(raw);
      if (!res.ok) {
        amtInput.closest('.amount-box').classList.add('input-error');
        amtErr.textContent = res.error;
        amtErr.classList.remove('hidden');
      } else {
        amtInput.closest('.amount-box').classList.remove('input-error');
        amtErr.classList.add('hidden');
      }
    });

    // 用途输入
    const purposeInput = pageEl.querySelector('#entryPurposeInput');
    const purposeErr = pageEl.querySelector('#entryPurposeError');
    purposeInput.addEventListener('input', () => {
      form.purpose = purposeInput.value;
      markFormChanged();
      if (purposeInput.value.trim()) {
        purposeInput.classList.remove('input-error');
        purposeErr.classList.add('hidden');
      }
    });

    // 打开分类/标签管理弹层
    pageEl.querySelector('#btnOpenCatManager').onclick = (e) => {
      Components.openMetadataManagerModal('categories', null, e.currentTarget);
    };
    pageEl.querySelector('#btnOpenTagManager').onclick = (e) => {
      Components.openMetadataManagerModal('tags', null, e.currentTarget);
    };

    // 单日期日历浮层
    const dateBtn = pageEl.querySelector('#entryDateBtn');
    dateBtn.onclick = () => {
      Components.openSingleDatePopover(dateBtn, {
        value: form.date,
        onSelect(ymd) {
          form.date = ymd;
          markFormChanged();
          renderEntryPage(true);
        }
      });
    };

    // 时间轮盘浮层
    const timeBtn = pageEl.querySelector('#entryTimeBtn');
    timeBtn.onclick = () => {
      Components.openTimeWheelPopover(timeBtn, {
        value: form.time,
        onConfirm(timeVal) {
          form.time = timeVal;
          markFormChanged();
          renderEntryPage(true);
        }
      });
    };

    const quickClearTime = pageEl.querySelector('#btnQuickClearTime');
    if (quickClearTime) {
      quickClearTime.onclick = () => {
        form.time = null;
        markFormChanged();
        renderEntryPage(true);
      };
    }

    // 支付方式
    pageEl.querySelectorAll('#entryPayMethods [data-pay-val]').forEach((btn) => {
      btn.onclick = () => {
        form.paymentMethod = btn.dataset.payVal;
        markFormChanged();
        renderEntryPage(true);
      };
    });

    // 备注
    const noteInput = pageEl.querySelector('#entryNoteInput');
    const noteCount = pageEl.querySelector('#entryNoteCount');
    noteInput.addEventListener('input', () => {
      form.note = noteInput.value;
      noteCount.textContent = `${form.note.length} / 500`;
      markFormChanged();
    });

    // 存为草稿
    pageEl.querySelector('#btnSaveDraft').onclick = () => {
      if (app.state.demoState === 'save_failed') {
        app.state.entryStatus = { kind: 'save-failed' };
        app.state.entryErrors = {
          banner: '草稿保存失败：当前处于“保存失败”异常演示状态，您的输入已完整保留在页面中。'
        };
        renderEntryPage(true);
        return;
      }
      const timeStr = formatCurrentDemoClock();
      app.state.savedDraft = {
        savedTime: timeStr,
        form: JSON.parse(JSON.stringify(form))
      };
      app.state.entryDirty = false;
      app.state.entryErrors = {};
      app.state.entryStatus = { kind: 'draft-saved', time: timeStr };
      renderEntryPage(true);
      app.showToast(`草稿已暂存于页面演示内存 · ${timeStr}`);
    };

    // 保存账单
    pageEl.querySelector('#btnSaveBill').onclick = () => {
      submitEntryBill();
    };
  }

  function submitEntryBill() {
    const app = window.StarFlow.App;
    const form = app.state.entryForm;
    const nextErrors = {};

    const amtRes = Domain.parseAmountToCent(form.amountText);
    if (!amtRes.ok) {
      nextErrors.amount = amtRes.error;
    }

    const trimmedPurpose = String(form.purpose || '').trim();
    if (!trimmedPurpose) {
      nextErrors.purpose = '请填写账单用途或商户说明';
    }

    const cat = app.state.data.categories.find((c) => c.id === form.categoryId && c.enabled);
    if (!cat || !Domain.isCategoryCompatible(cat, form.type)) {
      nextErrors.category = '请选择一个与当前收支类型兼容的启用分类';
    }

    if (!Domain.parseYmd(form.date) || form.date > DEMO_TODAY) {
      nextErrors.date = '请选择不晚于今天的合法日期';
    }

    if (Object.keys(nextErrors).length > 0) {
      app.state.entryErrors = nextErrors;
      renderEntryPage(true);
      return;
    }

    if (app.state.demoState === 'save_failed') {
      app.state.entryStatus = { kind: 'save-failed' };
      app.state.entryErrors = {
        banner: '账单保存失败：模拟写入故障，未丢失任何输入内容。切回“正常”演示状态后可直接点击“保存账单”重试。'
      };
      renderEntryPage(true);
      return;
    }

    const timePrecision = form.time ? 'SECOND' : 'DATE';
    const occurredAt = form.time ? `${form.date}T${form.time}:00` : `${form.date}T00:00:00`;
    const nowClock = formatCurrentDemoClock();
    const createdStamp = `${DEMO_TODAY}T${nowClock}:00`;

    const newBill = {
      id: `bill-${Date.now()}`,
      amountCent: amtRes.cent,
      type: form.type,
      occurredAt,
      timePrecision,
      merchantOrPurpose: trimmedPurpose,
      categoryId: form.categoryId,
      tagIds: [...(form.tagIds || [])],
      paymentMethod: form.paymentMethod || '',
      note: String(form.note || '').trim(),
      source: 'MANUAL',
      importBatchId: null,
      createdAt: createdStamp,
      updatedAt: createdStamp
    };

    app.state.data.bills.unshift(newBill);

    app.state.entryForm = {
      type: form.type,
      amountText: '',
      purpose: '',
      categoryId: form.categoryId,
      date: form.date,
      time: null,
      tagIds: [],
      paymentMethod: form.paymentMethod,
      note: ''
    };
    aiDraftText = '';
    app.state.savedDraft = null;
    app.state.entryDirty = false;
    app.state.entryErrors = {};
    app.state.entryWarnMessage = '';
    app.state.entryStatus = { kind: 'bill-saved', time: nowClock };

    renderEntryPage(false);
    app.showToast(`已保存一笔${newBill.type === 'INCOME' ? '收入' : '支出'}：${Domain.formatSignedBillAmount(newBill.amountCent, newBill.type)}`);
  }

  /* ==========================================================================
     右侧记一笔上下文栏（sticky，本月概览 + 12 个月迷你趋势 + 4 条最近账单 + 原位展开浮层）
     ========================================================================== */

  function renderContextRail() {
    const app = window.StarFlow.App;
    const rail = document.getElementById('entryContextRail');
    if (!rail) return;

    if (app.state.route !== 'ENTRY') {
      closeRecentInplaceOverlay(false);
      return;
    }

    const bills = app.state.data.bills;
    const catMap = new Map(app.state.data.categories.map((c) => [c.id, c]));
    const todayP = Domain.parseYmd(DEMO_TODAY);
    const curYmPrefix = `${todayP.y}-${String(todayP.m).padStart(2, '0')}`;

    let monthExpenseCent = 0;
    let monthIncomeCent = 0;
    const monthlyExpenseArr = Array(12).fill(0);

    for (const b of bills) {
      const d = Domain.getBillDateStr(b);
      if (d.startsWith(curYmPrefix)) {
        if (b.type === 'INCOME') monthIncomeCent += b.amountCent;
        else monthExpenseCent += b.amountCent;
      }
      if (d.startsWith(`${todayP.y}-`) && b.type === 'EXPENSE') {
        const mIdx = Number(d.slice(5, 7)) - 1;
        if (mIdx >= 0 && mIdx < 12) monthlyExpenseArr[mIdx] += b.amountCent;
      }
    }

    const monthBalanceCent = monthIncomeCent - monthExpenseCent;
    const maxMonthExp = Math.max(...monthlyExpenseArr, 0);

    // 默认显示 4 条最近账单（只读，不提供删除）
    const recentFour = Domain.sortBills(bills, 'occurredDesc').slice(0, 4);

    rail.innerHTML = `
      <!-- 1. 本月概览 -->
      <section class="rail-card" aria-label="${todayP.m}月收支概览">
        <div class="rail-card-header">
          <span class="rail-card-title">${todayP.m} 月概览</span>
          <span class="rail-card-meta">${todayP.y}</span>
        </div>
        <div class="overview-stat-main">
          <div class="overview-stat-label">本月支出</div>
          <div class="overview-stat-value">${Domain.formatYuan(monthExpenseCent)}</div>
        </div>
        <div class="overview-sub-row">
          <div>
            <div class="overview-mini-label">本月收入</div>
            <div class="overview-mini-val income">${Domain.formatYuan(monthIncomeCent)}</div>
          </div>
          <div>
            <div class="overview-mini-label">本月结余</div>
            <div class="overview-mini-val">${Domain.formatYuan(monthBalanceCent)}</div>
          </div>
        </div>
      </section>

      <!-- 2. 月度趋势 -->
      <section class="rail-card" aria-label="年度月支出迷你趋势">
        <div class="rail-card-header" style="margin-bottom:6px;">
          <span class="rail-card-title">月度趋势</span>
          <span class="rail-card-meta">1–12月</span>
        </div>
        <div class="mini-trend-bars">
          ${monthlyExpenseArr.map((val, idx) => {
            const isCur = idx + 1 === todayP.m;
            const isEmpty = val === 0;
            const hPct = maxMonthExp > 0 && val > 0 ? Math.max(12, Math.round((val / maxMonthExp) * 100)) : 4;
            return `
              <div class="mini-bar-col ${isCur ? 'current' : ''}" title="${todayP.y}年${idx + 1}月支出：${Domain.formatYuan(val)}">
                <div class="mini-bar-track">
                  <div class="mini-bar-fill ${isCur ? 'current' : ''} ${isEmpty ? 'empty' : ''}" style="height:${hPct}%;"></div>
                </div>
                <span class="mini-bar-month">${idx + 1}</span>
              </div>
            `;
          }).join('')}
        </div>
      </section>

      <!-- 3. 最近账单（默认 4 条，点击原位浮层展开且不覆盖锚点首行、不推挤其他行） -->
      <section class="rail-card" aria-label="最近账单">
        <div class="rail-card-header">
          <span class="rail-card-title">最近账单</span>
          <button type="button" class="link-btn" id="btnRailViewAllBills">查看全部</button>
        </div>

        ${recentFour.length === 0 ? `
          <div style="padding:18px 8px;text-align:center;color:var(--text-tertiary);font-size:12.5px;">
            暂无账单记录，在左侧记一笔后将在此实时显示。
          </div>
        ` : `
          <div class="recent-bills-list" id="recentBillsList">
            ${recentFour.map((bill) => {
              const cat = catMap.get(bill.categoryId);
              const dateStr = Domain.getBillDateStr(bill);
              const rel = Domain.getRelativeDayLabel(dateStr);
              const timeDisp = Domain.getBillTimeDisplay(bill);
              const isExp = expandedRecentBillId === bill.id;
              return `
                <button
                  type="button"
                  class="recent-bill-row ${isExp ? 'expanded-anchor' : ''}"
                  data-recent-bill="${bill.id}"
                  aria-expanded="${isExp}"
                >
                  <span class="recent-bill-left">
                    <span class="cat-badge-dot" style="background:${(cat?.colorHex || '#777777')}18;color:${cat?.colorHex || '#777777'};">
                      ${icon(cat?.iconKey || 'inbox')}
                    </span>
                    <span class="recent-bill-info">
                      <div class="recent-bill-purpose">${Domain.escapeHtml(bill.merchantOrPurpose)}</div>
                      <div class="recent-bill-meta">${rel} ${timeDisp === '未记录时间' ? '· 未记录时间' : timeDisp} · ${Domain.escapeHtml(cat?.name || '未分类')}</div>
                    </span>
                  </span>
                  <span class="recent-bill-amount ${bill.type === 'INCOME' ? 'income' : 'expense'}">
                    ${Domain.formatSignedBillAmount(bill.amountCent, bill.type)}
                  </span>
                </button>
              `;
            }).join('')}
          </div>
        `}
      </section>
    `;

    rail.querySelector('#btnRailViewAllBills').onclick = () => {
      closeRecentInplaceOverlay(false);
      app.requestNavigateTo('BILLS', rail.querySelector('#btnRailViewAllBills'));
    };

    rail.querySelectorAll('[data-recent-bill]').forEach((rowBtn) => {
      rowBtn.onclick = (e) => {
        e.stopPropagation();
        const billId = rowBtn.dataset.recentBill;
        if (expandedRecentBillId === billId) {
          closeRecentInplaceOverlay(true);
        } else {
          openRecentInplaceOverlay(billId, rowBtn);
        }
      };
    });

    if (expandedRecentBillId) {
      const anchorBtn = rail.querySelector(`[data-recent-bill="${expandedRecentBillId}"]`);
      if (anchorBtn) {
        openRecentInplaceOverlay(expandedRecentBillId, anchorBtn, false);
      } else {
        expandedRecentBillId = null;
      }
    }
  }

  /**
   * 原位展开最近账单详情浮层：
   * - 触发账单行保持可见，绝不覆盖触发账单首行（定位在触发行紧下方 rect.bottom + 6）
   * - 相对触发账单行与最近账单卡片水平居中，不向左侧表单区拓展
   * - 不推挤其他账单行，不提供删除
   */
  function openRecentInplaceOverlay(billId, anchorRowEl, moveFocus = true) {
    const app = window.StarFlow.App;
    const bill = app.state.data.bills.find((b) => b.id === billId);
    if (!bill || !anchorRowEl) return;

    expandedRecentBillId = billId;
    document.querySelectorAll('.recent-bill-row').forEach((el) => {
      const match = el.dataset.recentBill === billId;
      el.classList.toggle('expanded-anchor', match);
      el.setAttribute('aria-expanded', String(match));
    });

    const cat = app.state.data.categories.find((c) => c.id === bill.categoryId);
    const tagMap = new Map(app.state.data.tags.map((t) => [t.id, t]));
    const dateStr = Domain.getBillDateStr(bill);
    const timeDisp = Domain.getBillTimeDisplay(bill);
    const payLabel = Domain.getPaymentLabel(bill.paymentMethod, PAYMENT_METHODS);

    const overlayRoot = document.getElementById('floatingOverlayRoot');
    overlayRoot.innerHTML = `
      <div class="recent-inplace-overlay" id="activeRecentOverlay" role="dialog" aria-label="最近账单摘要详情" tabindex="-1">
        <div class="inplace-top" style="padding-bottom:9px;">
          <div class="inplace-title-group">
            <div>
              <div class="inplace-purpose">${Domain.escapeHtml(bill.merchantOrPurpose)}</div>
              <div class="inplace-sub">${Domain.formatChineseDate(dateStr)} · ${timeDisp} · ${Domain.escapeHtml(cat?.name || '未分类')}</div>
            </div>
          </div>
          <div class="inplace-amount ${bill.type === 'INCOME' ? 'income' : 'expense'}">
            ${Domain.formatSignedBillAmount(bill.amountCent, bill.type)}
          </div>
        </div>

        <div class="inplace-details" style="padding:9px 0;row-gap:6px;">
          <div class="inplace-dt">标签</div>
          <div class="inplace-dd">
            ${(bill.tagIds && bill.tagIds.length > 0)
              ? bill.tagIds.map((tid) => {
                  const t = tagMap.get(tid);
                  return t ? `<span class="mini-tag-chip">${Domain.escapeHtml(t.name)}</span>` : '';
                }).join('')
              : '<span style="color:var(--text-tertiary);">无标签</span>'}
          </div>

          <div class="inplace-dt">支付方式</div>
          <div class="inplace-dd">${Domain.escapeHtml(payLabel)}</div>

          <div class="inplace-dt">备注</div>
          <div class="inplace-dd">${bill.note ? Domain.escapeHtml(bill.note) : '<span style="color:var(--text-tertiary);">无备注</span>'}</div>
        </div>

        <div class="inplace-actions" style="padding-top:8px;">
          <button type="button" class="btn btn-sm" id="btnInplaceViewDetail">查看详情</button>
          <button type="button" class="btn btn-sm btn-primary" id="btnInplaceEditBill">编辑账单</button>
        </div>
      </div>
    `;

    const panel = document.getElementById('activeRecentOverlay');
    positionInplacePanel(panel, anchorRowEl);

    panel.querySelector('#btnInplaceViewDetail').onclick = () => {
      const targetId = bill.id;
      closeRecentInplaceOverlay(false);
      app.jumpFromRecentToBills(targetId, false);
    };

    panel.querySelector('#btnInplaceEditBill').onclick = () => {
      const targetId = bill.id;
      closeRecentInplaceOverlay(false);
      app.jumpFromRecentToBills(targetId, true);
    };

    if (moveFocus) {
      requestAnimationFrame(() => {
        panel.querySelector('#btnInplaceViewDetail')?.focus();
      });
    }
  }

  function positionInplacePanel(panel, anchorEl) {
    const rect = anchorEl.getBoundingClientRect();
    const railCard = anchorEl.closest('.rail-card');
    const cardRect = railCard ? railCard.getBoundingClientRect() : rect;
    const panelWidth = Math.round(cardRect.width);
    const vw = window.innerWidth;
    const vh = window.innerHeight;

    // 相对触发账单行水平居中对齐（与最近账单卡片同宽居中，不向左侧表单区拓展，也不遮盖触发首行）
    let left = rect.left + (rect.width - panelWidth) / 2;
    if (left < 12) left = 12;
    if (left + panelWidth > vw - 12) left = vw - panelWidth - 12;

    const top = Math.round(rect.bottom + 6);
    const maxAvailH = Math.max(140, vh - top - 12);

    panel.style.width = `${panelWidth}px`;
    panel.style.left = `${Math.round(left)}px`;
    panel.style.top = `${top}px`;
    panel.style.maxHeight = `${Math.round(maxAvailH)}px`;
  }

  function repositionRecentOverlayIfOpen() {
    if (!expandedRecentBillId) return;
    const anchor = document.querySelector(`.recent-bill-row[data-recent-bill="${expandedRecentBillId}"]`);
    const panel = document.getElementById('activeRecentOverlay');
    if (anchor && panel) {
      positionInplacePanel(panel, anchor);
    }
  }

  function closeRecentInplaceOverlay(restoreFocus = false) {
    const prevId = expandedRecentBillId;
    expandedRecentBillId = null;

    document.querySelectorAll('.recent-bill-row').forEach((el) => {
      el.classList.remove('expanded-anchor');
      el.setAttribute('aria-expanded', 'false');
    });

    const panel = document.getElementById('activeRecentOverlay');
    const root = document.getElementById('floatingOverlayRoot');
    if (panel) {
      panel.classList.add('closing');
      setTimeout(() => {
        if (!expandedRecentBillId && root) root.innerHTML = '';
      }, 140);
    } else if (root) {
      root.innerHTML = '';
    }

    if (restoreFocus && prevId) {
      const rowBtn = document.querySelector(`.recent-bill-row[data-recent-bill="${prevId}"]`);
      rowBtn?.focus();
    }
  }

  function setExpandedRecentBillId(id) {
    expandedRecentBillId = id;
  }

  function getExpandedRecentBillId() {
    return expandedRecentBillId;
  }

  // 点击浮层外部或滚动导致锚点离开视野时自动收起
  document.addEventListener('mousedown', (e) => {
    if (!expandedRecentBillId) return;
    const panel = document.getElementById('activeRecentOverlay');
    if (panel && panel.contains(e.target)) return;
    if (e.target.closest('.recent-bill-row')) return;
    closeRecentInplaceOverlay(false);
  });

  window.addEventListener('scroll', () => {
    if (!expandedRecentBillId) return;
    const anchor = document.querySelector(`.recent-bill-row[data-recent-bill="${expandedRecentBillId}"]`);
    const rail = document.getElementById('entryContextRail');
    if (!anchor || !rail) {
      closeRecentInplaceOverlay(false);
      return;
    }
    const rRect = rail.getBoundingClientRect();
    const aRect = anchor.getBoundingClientRect();
    if (aRect.bottom < rRect.top + 8 || aRect.top > rRect.bottom - 8) {
      closeRecentInplaceOverlay(false);
    } else {
      const panel = document.getElementById('activeRecentOverlay');
      if (panel) positionInplacePanel(panel, anchor);
    }
  }, true);

  window.addEventListener('resize', repositionRecentOverlayIfOpen);

  window.StarFlow.PageEntry = {
    createEmptyEntryForm,
    hasMeaningfulFormInput,
    renderEntryPage,
    renderContextRail,
    closeRecentInplaceOverlay,
    repositionRecentOverlayIfOpen,
    setExpandedRecentBillId,
    getExpandedRecentBillId,
    isEntryAiPanelOpen,
    closeEntryAiPanel,
    formatCurrentDemoClock
  };
})();
