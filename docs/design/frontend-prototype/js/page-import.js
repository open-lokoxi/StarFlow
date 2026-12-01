/* ==========================================================================
   星记 StarFlow — “导入账单”四阶段状态机页面
   阶段：1.选择文件（选定后隐藏拖入区显示文件卡） → 2.确认导入信息（系统自动识别+胶囊AI开关）
        → 3.逐行预览与处理（单一勾选模型、精简6列、行详情展开、单一主状态区） → 4.提交结果
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};
  const { icon } = window.StarFlow.Icons;
  const { DEMO_TODAY, DEMO_IMPORT_SAMPLES } = window.StarFlow.MockData;
  const Domain = window.StarFlow.Domain;
  const Components = window.StarFlow.Components;

  const UNRECOGNIZED_HEADER_SAMPLE = {
    fileName: 'custom_export_unrecognized_demo.csv',
    sizeText: '1.2 KB',
    csvText: [
      '日期列X,款项数额,摘要用途,附注信息',
      '2026-11-28 12:10:00,28.50,二食堂瓦罐汤套餐,缺少标准收支列需确认',
      '2026-11-27 08:30:00,4.00,地铁通勤单程票,日常出行'
    ].join('\n')
  };

  function createInitialImportState(savedAiPref = false) {
    return {
      step: 1, // 1 | 2 | 3 | 4
      platform: 'ALIPAY', // ALIPAY | WECHAT
      selectedFile: null, // { fileName, sizeText, csvText }
      formatError: null,
      parsedCsv: null,    // { headers, rows }
      mapping: null,
      autoRecognizedKeys: {}, // 记录系统首次自动识别成功的字段
      aiEnabled: Boolean(savedAiPref),
      previewRows: [],
      statusFilter: 'ALL', // ALL | PENDING_HANDLE | DUPLICATE | INVALID | READY
      expandedDetailRowIds: [],
      commitError: '',
      resultSummary: null
    };
  }

  function loadConflictShowcaseIntoImport() {
    const app = window.StarFlow.App;
    const sample = DEMO_IMPORT_SAMPLES.ALIPAY;
    const parsed = Domain.parseCsvText(sample.csvText);
    const mapping = Domain.autoDetectMapping(parsed.headers);
    const imp = app.state.importState;

    imp.platform = 'ALIPAY';
    imp.selectedFile = {
      fileName: sample.fileName,
      sizeText: sample.sizeText,
      csvText: sample.csvText
    };
    imp.formatError = null;
    imp.parsedCsv = parsed;
    imp.mapping = mapping;
    imp.autoRecognizedKeys = buildAutoRecognizedFlags(mapping);
    imp.aiEnabled = true;
    imp.previewRows = Domain.buildImportPreviewRows(parsed, mapping, {
      categories: app.state.data.categories,
      existingBills: app.state.data.bills,
      aiEnabled: true
    });
    imp.statusFilter = 'ALL';
    imp.expandedDetailRowIds = [];
    imp.commitError = '';
    imp.step = 3;
  }

  function buildAutoRecognizedFlags(mapping) {
    const flags = {};
    for (const k of Object.keys(mapping || {})) {
      flags[k] = Boolean(mapping[k]);
    }
    return flags;
  }

  function renderImportPage() {
    const app = window.StarFlow.App;
    const pageEl = document.getElementById('pageImport');
    const imp = app.state.importState;

    const stepsMeta = [
      { n: 1, label: '选择文件' },
      { n: 2, label: '确认导入信息' },
      { n: 3, label: '逐行预览与处理' },
      { n: 4, label: '提交结果' }
    ];

    pageEl.innerHTML = `
      <div class="import-page-wrap">
        <div class="page-header" style="margin-bottom:0;">
          <div>
            <h1 id="importPageTitle" class="page-title">导入账单</h1>
            <p class="page-subtitle">本地自动识别 CSV 字段并逐行预览，不向任何网络或云端上传账单文件。</p>
          </div>
          ${imp.step > 1 && imp.step < 4 ? `
            <button type="button" class="btn btn-sm" id="btnCancelImportFlow">取消导入</button>
          ` : ''}
        </div>

        <!-- 四阶段步骤条 -->
        <div class="surface-card import-stepper" role="list" aria-label="导入账单步骤">
          ${stepsMeta.map((s) => {
            const cls = imp.step === s.n ? 'active' : (imp.step > s.n ? 'done' : '');
            return `
              <div class="step-node ${cls}" role="listitem" aria-current="${imp.step === s.n ? 'step' : 'false'}">
                <span class="step-index">${imp.step > s.n ? '✓' : s.n}</span>
                <span style="font-size:13.5px;font-weight:${imp.step === s.n ? '600' : '500'};">${s.label}</span>
              </div>
            `;
          }).join('')}
        </div>

        <div id="importStageBody"></div>
      </div>
    `;

    const cancelBtn = pageEl.querySelector('#btnCancelImportFlow');
    if (cancelBtn) {
      cancelBtn.onclick = () => {
        app.state.importState = createInitialImportState(app.state.prefs.importAiEnabled);
        renderImportPage();
        app.showToast('已取消本次导入会话');
      };
    }

    const body = pageEl.querySelector('#importStageBody');
    if (imp.step === 1) renderStep1ChooseFile(body, imp);
    else if (imp.step === 2) renderStep2ConfirmInfo(body, imp);
    else if (imp.step === 3) renderStep3Preview(body, imp);
    else renderStep4Result(body, imp);
  }

  /* ==========================================================================
     阶段 1：选择文件（文件选择成功后完全隐藏拖入上传区，只展示文件信息卡）
     ========================================================================== */

  function renderStep1ChooseFile(container, imp) {
    const platLabel = imp.platform === 'ALIPAY' ? '支付宝' : '微信';

    container.innerHTML = `
      <div class="surface-card" style="padding:22px 24px;display:flex;flex-direction:column;gap:18px;">
        <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:12px;">
          <div style="display:flex;align-items:center;gap:10px;">
            <span class="field-label">账单来源</span>
            <div class="segmented-control" id="importPlatformSeg" role="radiogroup" aria-label="导入来源平台">
              <button type="button" class="seg-btn ${imp.platform === 'ALIPAY' ? 'active' : ''}" data-plat="ALIPAY">支付宝</button>
              <button type="button" class="seg-btn ${imp.platform === 'WECHAT' ? 'active' : ''}" data-plat="WECHAT">微信</button>
            </div>
          </div>

          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            <button type="button" class="btn btn-sm btn-soft" id="btnLoadDemoSample">
              载入${platLabel}演示样本 CSV
            </button>
            <button type="button" class="btn btn-sm btn-ghost" id="btnLoadUnrecogSample" title="演示自动识别失败项高亮为需要确认">
              演示含“需要确认”列样本
            </button>
            <button type="button" class="btn btn-sm btn-ghost" id="btnSimulateXlsxError">
              演示 .xlsx 格式拦截
            </button>
          </div>
        </div>

        ${imp.formatError ? `
          <div class="empty-state-card" style="padding:28px 20px;border-color:#F5C2BC;background:var(--expense-soft);">
            <div style="color:var(--error);">${icon('alert')}</div>
            <h2 class="empty-title" style="color:var(--error);">${Domain.escapeHtml(imp.formatError.title)}</h2>
            <p class="empty-desc">${Domain.escapeHtml(imp.formatError.desc)}</p>
            <button type="button" class="btn btn-sm" id="btnResetFormatErr">更换文件</button>
          </div>
        ` : imp.selectedFile ? `
          <!-- 文件选择成功后完全隐藏拖入上传区，仅展示文件信息卡 -->
          <div class="import-file-card" id="selectedFileInfoCard" role="region" aria-label="已选导入文件信息">
            <div style="display:flex;align-items:center;gap:12px;min-width:0;">
              <div style="width:40px;height:40px;border-radius:12px;background:var(--brand-soft);color:var(--brand);display:flex;align-items:center;justify-content:center;flex-shrink:0;">
                ${icon('check')}
              </div>
              <div style="min-width:0;">
                <div style="font-weight:600;font-size:14.5px;color:var(--text-primary);word-break:break-all;">
                  ${Domain.escapeHtml(imp.selectedFile.fileName)}
                </div>
                <div class="num" style="font-size:12.5px;color:var(--text-secondary);margin-top:2px;">
                  来源：<strong>${platLabel}</strong> &nbsp;·&nbsp; 大小：<strong>${Domain.escapeHtml(imp.selectedFile.sizeText)}</strong> &nbsp;·&nbsp; 本地读取未上传
                </div>
              </div>
            </div>

            <div style="display:flex;align-items:center;gap:10px;flex-shrink:0;">
              <button type="button" class="btn btn-sm btn-danger" id="btnRemoveSelectedFile">移除</button>
              <button type="button" class="btn btn-primary" id="btnGoStep2">继续</button>
            </div>
          </div>
        ` : `
          <div class="dropzone-box" id="csvDropzone" tabindex="0" role="button" aria-label="拖入账单 CSV 文件或点击选择本地文件">
            <div style="width:44px;height:44px;border-radius:14px;background:var(--brand-soft);color:var(--brand);display:flex;align-items:center;justify-content:center;">
              ${icon('uploadTray')}
            </div>
            <div style="font-size:15px;font-weight:600;">拖入账单 CSV 文件到此处，或点击选择文件</div>
            <div style="font-size:12.5px;color:var(--text-secondary);">
              支持：<strong>CSV（UTF-8）</strong> &nbsp;|&nbsp; <span style="color:var(--warning);">Excel（.xls / .xlsx）当前尚未支持</span>
            </div>
            <input type="file" id="csvFileInput" accept=".csv,.xls,.xlsx" class="hidden" />
            <button type="button" class="btn btn-sm" id="btnPickLocalCsv" style="margin-top:4px;">选择文件</button>
          </div>
        `}
      </div>
    `;

    container.querySelectorAll('#importPlatformSeg .seg-btn').forEach((btn) => {
      btn.onclick = () => {
        imp.platform = btn.dataset.plat;
        renderImportPage();
      };
    });

    container.querySelector('#btnLoadDemoSample').onclick = () => {
      const sample = DEMO_IMPORT_SAMPLES[imp.platform];
      imp.formatError = null;
      imp.selectedFile = {
        fileName: sample.fileName,
        sizeText: sample.sizeText,
        csvText: sample.csvText
      };
      renderImportPage();
    };

    container.querySelector('#btnLoadUnrecogSample').onclick = () => {
      imp.formatError = null;
      imp.selectedFile = {
        fileName: UNRECOGNIZED_HEADER_SAMPLE.fileName,
        sizeText: UNRECOGNIZED_HEADER_SAMPLE.sizeText,
        csvText: UNRECOGNIZED_HEADER_SAMPLE.csvText
      };
      renderImportPage();
    };

    container.querySelector('#btnSimulateXlsxError').onclick = () => {
      imp.selectedFile = null;
      imp.formatError = {
        title: '无法识别该文件（Excel 尚未实现）',
        desc: '检测到文件为 .xlsx 格式。首版仅支持标准 CSV 文件解析，请导出或更换为 CSV 文件。'
      };
      renderImportPage();
    };

    container.querySelector('#btnResetFormatErr')?.addEventListener('click', () => {
      imp.formatError = null;
      renderImportPage();
    });

    const fileInput = container.querySelector('#csvFileInput');
    const dropzone = container.querySelector('#csvDropzone');

    const handleBrowserFile = (file) => {
      if (!file) return;
      const lower = file.name.toLowerCase();
      if (lower.endsWith('.xls') || lower.endsWith('.xlsx')) {
        imp.selectedFile = null;
        imp.formatError = {
          title: `无法识别文件“${file.name}”`,
          desc: 'Excel（.xls / .xlsx）解析尚未实现，请选择 CSV 格式账单文件。'
        };
        renderImportPage();
        return;
      }
      if (!lower.endsWith('.csv')) {
        imp.selectedFile = null;
        imp.formatError = {
          title: '无法识别该文件',
          desc: '请选择扩展名为 .csv 的文本账单文件。'
        };
        renderImportPage();
        return;
      }
      const reader = new FileReader();
      reader.onload = () => {
        const text = String(reader.result || '');
        const kb = Math.max(0.1, file.size / 1024).toFixed(1);
        imp.formatError = null;
        imp.selectedFile = {
          fileName: file.name,
          sizeText: `${kb} KB`,
          csvText: text
        };
        renderImportPage();
      };
      reader.readAsText(file, 'utf-8');
    };

    if (dropzone && fileInput) {
      container.querySelector('#btnPickLocalCsv').onclick = (e) => {
        e.stopPropagation();
        fileInput.click();
      };
      dropzone.onclick = (e) => {
        if (e.target.id !== 'btnPickLocalCsv') fileInput.click();
      };
      dropzone.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          fileInput.click();
        }
      });
      fileInput.onchange = () => handleBrowserFile(fileInput.files?.[0]);

      dropzone.addEventListener('dragover', (e) => {
        e.preventDefault();
        dropzone.classList.add('drag-over');
      });
      dropzone.addEventListener('dragleave', () => dropzone.classList.remove('drag-over'));
      dropzone.addEventListener('drop', (e) => {
        e.preventDefault();
        dropzone.classList.remove('drag-over');
        handleBrowserFile(e.dataTransfer?.files?.[0]);
      });
    }

    container.querySelector('#btnRemoveSelectedFile')?.addEventListener('click', () => {
      imp.selectedFile = null;
      renderImportPage();
    });

    container.querySelector('#btnGoStep2')?.addEventListener('click', () => {
      const parsed = Domain.parseCsvText(imp.selectedFile.csvText);
      if (!parsed.headers.length || !parsed.rows.length) {
        imp.formatError = {
          title: '无法识别该 CSV 文件内容',
          desc: '文件中未检测到有效的表头或业务数据行，请更换文件后重试。'
        };
        imp.selectedFile = null;
        renderImportPage();
        return;
      }
      imp.parsedCsv = parsed;
      imp.mapping = Domain.autoDetectMapping(parsed.headers);
      imp.autoRecognizedKeys = buildAutoRecognizedFlags(imp.mapping);
      imp.step = 2;
      renderImportPage();
    });
  }

  /* ==========================================================================
     阶段 2：确认导入信息（只展示系统自动识别结果，成功项打勾，失败项高亮为“需要确认”，保留胶囊 AI 开关）
     ========================================================================== */

  function renderStep2ConfirmInfo(container, imp) {
    const app = window.StarFlow.App;
    const headers = imp.parsedCsv.headers;
    const sampleRows = imp.parsedCsv.rows.slice(0, 3);
    const aiUnavailable = app.state.demoState === 'ai_unavailable';
    const effectiveAi = aiUnavailable ? false : imp.aiEnabled;

    const fieldDefs = [
      { key: 'dateCol', label: '发生日期/时间', req: true },
      { key: 'amountCol', label: '金额', req: true },
      { key: 'typeCol', label: '收支类型', req: true },
      { key: 'purposeCol', label: '用途 / 商品说明', req: false },
      { key: 'categoryCol', label: '原分类', req: false },
      { key: 'paymentCol', label: '支付方式', req: false }
    ];

    const missingRequired = !imp.mapping.dateCol || !imp.mapping.amountCol || !imp.mapping.typeCol;

    container.innerHTML = `
      <div class="surface-card" style="padding:20px 22px;display:flex;flex-direction:column;gap:16px;">
        <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px;">
          <div>
            <div style="font-size:15px;font-weight:600;">系统自动识别结果确认</div>
            <div style="font-size:12.5px;color:var(--text-secondary);">
              已自动识别 ${imp.parsedCsv.rows.length} 行记录的核心字段；自动识别成功项直接打勾，无法自动判断的必填项需人工确认后才能继续。
            </div>
          </div>
          <span class="mini-tag-chip">${Domain.escapeHtml(imp.selectedFile.fileName)}</span>
        </div>

        <div class="auto-recog-grid">
          ${fieldDefs.map((f) => {
            const mappedCol = imp.mapping[f.key];
            const wasAuto = Boolean(imp.autoRecognizedKeys[f.key]);
            if (wasAuto && mappedCol) {
              return `
                <div class="auto-recog-item recognized">
                  <div style="display:flex;align-items:center;justify-content:space-between;">
                    <span style="font-size:13px;font-weight:600;color:var(--text-primary);">${f.label}</span>
                    <span class="status-badge valid">✓ 已自动识别</span>
                  </div>
                  <div style="font-size:12px;color:var(--text-secondary);">
                    对应列：<strong>${Domain.escapeHtml(mappedCol)}</strong>
                  </div>
                </div>
              `;
            }

            if (f.req) {
              // 自动识别失败的必填项：高亮为“需要确认”，由用户明确选择或确认，无法确认时不能伪造成功
              return `
                <div class="auto-recog-item needs-confirm">
                  <div style="display:flex;align-items:center;justify-content:space-between;">
                    <span style="font-size:13px;font-weight:600;color:var(--text-primary);">${f.label} *</span>
                    <span class="status-badge pending">${mappedCol ? '✓ 已人工确认' : '需要确认'}</span>
                  </div>
                  <select data-confirm-col="${f.key}" class="select-input" style="height:30px;font-size:12.5px;padding:0 8px;" aria-label="确认 ${f.label} 对应列">
                    <option value="">— 请确认对应列 —</option>
                    ${headers.map((h) => `<option value="${Domain.escapeHtml(h)}" ${mappedCol === h ? 'selected' : ''}>${Domain.escapeHtml(h)}</option>`).join('')}
                  </select>
                </div>
              `;
            }

            return `
              <div class="auto-recog-item">
                <div style="display:flex;align-items:center;justify-content:space-between;">
                  <span style="font-size:13px;font-weight:500;color:var(--text-secondary);">${f.label}</span>
                  <span style="font-size:11.5px;color:var(--text-tertiary);">未包含（可选）</span>
                </div>
                <div style="font-size:12px;color:var(--text-tertiary);">导入时使用默认值或留空</div>
              </div>
            `;
          }).join('')}
        </div>

        <!-- AI 增强导入会话开关（保留胶囊滑块样式，记住上次状态，新用户默认关闭） -->
        <div class="ai-switch-row" id="importAiSwitchRow" title="点击切换 AI 增强导入">
          <div style="display:flex;flex-direction:column;gap:3px;">
            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <span style="font-size:14px;font-weight:600;">AI 增强导入</span>
              <button
                type="button"
                class="icon-btn"
                id="btnAiImportHelp"
                style="width:22px;height:22px;border-radius:50%;border:1px solid var(--border-strong);font-size:12px;"
                aria-label="查看 AI 增强导入说明"
              >ⓘ</button>
              <span class="ai-demo-tag ${aiUnavailable ? 'unavailable' : ''}">
                ${aiUnavailable ? 'AI 分析暂不可用 · 已自动回退普通导入' : '交互演示 · 当前未接入真实模型'}
              </span>
            </div>
            <div style="font-size:12px;color:var(--text-secondary);">
              ${aiUnavailable
                ? '当前 AI 服务不可用，已自动回退为普通导入模式（仅依据文件原分类识别，缺失分类可在下一步统一指定）。'
                : '记住上次选择，新用户默认关闭。开启后分析全部导入行生成候选分类，冲突项进入下一步由您决策。'}
            </div>
          </div>

          <div class="ai-switch-control-group">
            <span style="font-size:12.5px;font-weight:600;color:${effectiveAi ? 'var(--brand)' : 'var(--text-secondary)'};">
              ${effectiveAi ? '开启' : '关闭'}
            </span>
            <button
              type="button"
              role="switch"
              id="importAiCapsuleSwitch"
              class="capsule-switch"
              aria-checked="${effectiveAi}"
              aria-label="AI 增强导入开关"
              ${aiUnavailable ? 'disabled' : ''}
            >
              <span class="capsule-switch-thumb"></span>
            </button>
          </div>
        </div>

        <!-- 前 3 行脱敏样例 -->
        <div>
          <div style="font-size:13px;font-weight:600;margin-bottom:8px;">前 3 行脱敏数据样例</div>
          <div class="data-table-wrap">
            <table class="data-table">
              <thead>
                <tr>
                  <th>行号</th>
                  ${headers.map((h) => `<th>${Domain.escapeHtml(h)}</th>`).join('')}
                </tr>
              </thead>
              <tbody>
                ${sampleRows.map((r, i) => `
                  <tr>
                    <td class="num">#${i + 1}</td>
                    ${headers.map((_, cIdx) => `<td>${Domain.escapeHtml(r[cIdx] || '—')}</td>`).join('')}
                  </tr>
                `).join('')}
              </tbody>
            </table>
          </div>
        </div>

        <div style="display:flex;align-items:center;justify-content:space-between;padding-top:4px;">
          <button type="button" class="btn" id="btnBackStep1">返回重选文件</button>
          <div style="display:flex;align-items:center;gap:10px;">
            ${missingRequired ? `<span style="font-size:12.5px;color:var(--warning);font-weight:500;">请先确认上方标有“需要确认”的必填项（若文件缺少必填列请返回更换文件）</span>` : ''}
            <button type="button" class="btn btn-primary" id="btnGoStep3" ${missingRequired ? 'disabled' : ''}>
              ${aiUnavailable ? '继续普通导入预览' : '下一步：逐行预览与处理'}
            </button>
          </div>
        </div>
      </div>
    `;

    container.querySelectorAll('[data-confirm-col]').forEach((sel) => {
      sel.onchange = () => {
        imp.mapping[sel.dataset.confirmCol] = sel.value;
        renderImportPage();
      };
    });

    const toggleAiSwitch = () => {
      if (aiUnavailable) return;
      imp.aiEnabled = !imp.aiEnabled;
      app.saveDemoPreference('importAiEnabled', imp.aiEnabled);
      renderImportPage();
    };

    const switchRow = container.querySelector('#importAiSwitchRow');
    const switchBtn = container.querySelector('#importAiCapsuleSwitch');
    const helpBtn = container.querySelector('#btnAiImportHelp');

    helpBtn.onclick = (e) => {
      e.stopPropagation();
      app.showToast('AI 增强导入为本地演示规则，不调用远程模型，结果仅作候选且冲突需人工确认');
    };
    switchBtn.onclick = (e) => {
      e.stopPropagation();
      toggleAiSwitch();
    };
    switchRow.onclick = (e) => {
      if (e.target.closest('#btnAiImportHelp')) return;
      toggleAiSwitch();
    };

    container.querySelector('#btnBackStep1').onclick = () => {
      imp.step = 1;
      renderImportPage();
    };

    container.querySelector('#btnGoStep3').onclick = () => {
      if (missingRequired) return;
      imp.previewRows = Domain.buildImportPreviewRows(imp.parsedCsv, imp.mapping, {
        categories: app.state.data.categories,
        existingBills: app.state.data.bills,
        aiEnabled: effectiveAi
      });
      imp.statusFilter = 'ALL';
      imp.expandedDetailRowIds = [];
      imp.commitError = '';
      imp.step = 3;
      renderImportPage();
    };
  }

  /* ==========================================================================
     阶段 3：逐行预览与处理（单一一套勾选模型、6列精简表格、次要字段进详情、单一主状态区）
     ========================================================================== */

  function isPendingHandleRow(row) {
    return !row.isInvalid && (row.decisionState === 'CONFLICT' || row.decisionState === 'PENDING');
  }

  function renderStep3Preview(container, imp) {
    const app = window.StarFlow.App;
    const catMap = new Map(app.state.data.categories.map((c) => [c.id, c]));
    const aiUnavailable = app.state.demoState === 'ai_unavailable';
    const effectiveAi = aiUnavailable ? false : imp.aiEnabled;

    const allRows = imp.previewRows;
    const pendingHandleRows = allRows.filter(isPendingHandleRow);
    const selectedConflictRows = pendingHandleRows.filter((r) => r.selected);
    const duplicateRows = allRows.filter((r) => !r.isInvalid && !isPendingHandleRow(r) && r.isDuplicate);
    const invalidRows = allRows.filter((r) => r.isInvalid);
    const readyRows = allRows.filter((r) => !r.isInvalid && !r.isDuplicate && r.decisionState === 'RESOLVED');

    // 未处理冲突或待决策项不能提交；选中的无效行也不能强行写入
    const unresolvedCount = pendingHandleRows.length;
    const selectedInvalidCount = invalidRows.filter((r) => r.selected).length;
    const selectedValidImportCount = allRows.filter((r) => !r.isInvalid && r.selected).length;

    const visibleRows = allRows.filter((r) => {
      if (imp.statusFilter === 'PENDING_HANDLE') return isPendingHandleRow(r);
      if (imp.statusFilter === 'DUPLICATE') return !r.isInvalid && r.isDuplicate;
      if (imp.statusFilter === 'INVALID') return r.isInvalid;
      if (imp.statusFilter === 'READY') return !r.isInvalid && !r.isDuplicate && r.decisionState === 'RESOLVED';
      return true;
    });

    const eligibleMasterRows = imp.statusFilter === 'INVALID'
      ? visibleRows
      : visibleRows.filter((r) => !r.isInvalid);
    const allVisibleSelected = eligibleMasterRows.length > 0 && eligibleMasterRows.every((r) => r.selected);

    const statusHeadlineHtml = imp.commitError
      ? `<span style="color:var(--error);font-weight:600;">${icon('alert')} ${Domain.escapeHtml(imp.commitError)}</span>`
      : aiUnavailable
        ? `<span style="color:#8A540B;font-weight:500;">${icon('alert')} AI 分析暂不可用，已自动回退普通导入 · 待处理 <strong>${unresolvedCount}</strong> 项</span>`
        : `
          <span style="font-size:13px;color:var(--text-primary);">
            共 <strong class="num">${allRows.length}</strong> 行 · 待处理 <strong class="num" style="color:${unresolvedCount > 0 ? 'var(--warning)' : 'var(--text-primary)'};">${unresolvedCount}</strong> 项 · 疑似重复 <strong class="num">${duplicateRows.length}</strong> 项 · 无效 <strong class="num">${invalidRows.length}</strong> 项
            ${effectiveAi ? `<span class="ai-demo-tag" style="margin-left:6px;">AI 候选演示</span>` : ''}
          </span>
        `;

    container.innerHTML = `
      <div class="surface-card" style="padding:16px 18px;display:flex;flex-direction:column;gap:14px;">
        <!-- 只保留一个主状态区，不叠加多层横幅 -->
        <div class="import-main-status-zone ${imp.commitError ? 'has-error' : ''}" role="region" aria-label="导入预览主状态与批量操作区">
          <div class="import-status-top">
            <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
              ${statusHeadlineHtml}
            </div>

            <div class="segmented-control" id="importPreviewFilterSeg">
              <button type="button" class="seg-btn ${imp.statusFilter === 'ALL' ? 'active' : ''}" data-sf="ALL" style="min-height:26px;padding:0 10px;font-size:12px;">全部 (${allRows.length})</button>
              <button type="button" class="seg-btn ${imp.statusFilter === 'PENDING_HANDLE' ? 'active' : ''}" data-sf="PENDING_HANDLE" style="min-height:26px;padding:0 10px;font-size:12px;">待处理 (${pendingHandleRows.length})</button>
              <button type="button" class="seg-btn ${imp.statusFilter === 'DUPLICATE' ? 'active' : ''}" data-sf="DUPLICATE" style="min-height:26px;padding:0 10px;font-size:12px;">疑似重复 (${duplicateRows.length})</button>
              <button type="button" class="seg-btn ${imp.statusFilter === 'INVALID' ? 'active' : ''}" data-sf="INVALID" style="min-height:26px;padding:0 10px;font-size:12px;">无效 (${invalidRows.length})</button>
              <button type="button" class="seg-btn ${imp.statusFilter === 'READY' ? 'active' : ''}" data-sf="READY" style="min-height:26px;padding:0 10px;font-size:12px;">已就绪 (${readyRows.length})</button>
            </div>
          </div>

          <div class="import-status-bottom">
            <div style="font-size:12.5px;color:var(--text-secondary);">
              批量决策（仅作用于选中的冲突/待处理行，当前选中 <strong class="num" style="color:var(--text-primary);">${selectedConflictRows.length}</strong> 项）：
            </div>
            <div style="display:flex;flex-wrap:wrap;gap:6px;">
              <button type="button" class="btn btn-sm" id="btnBatchUseFile" ${selectedConflictRows.length === 0 ? 'disabled' : ''}>采用文件</button>
              <button type="button" class="btn btn-sm" id="btnBatchUseAi" ${selectedConflictRows.length === 0 || !effectiveAi ? 'disabled' : ''}>采用 AI</button>
              <button type="button" class="btn btn-sm" id="btnBatchPickOtherCat" ${selectedConflictRows.length === 0 ? 'disabled' : ''}>指定其他分类…</button>
              <button type="button" class="btn btn-sm" id="btnBatchUseDefault" ${selectedConflictRows.length === 0 ? 'disabled' : ''}>使用默认分类</button>
              ${invalidRows.length > 0 ? `
                <button type="button" class="btn btn-sm btn-danger" id="btnBatchSkipInvalid">
                  ${selectedInvalidCount > 0 ? `批量跳过已选无效行 (${selectedInvalidCount})` : `跳过全部无效行 (${invalidRows.length})`}
                </button>
              ` : ''}
            </div>
          </div>
        </div>

        <!-- 单一一套勾选模型 + 精简 6 列预览表格：选择、日期、金额、用途、分类、状态 -->
        <div class="data-table-wrap">
          <table class="data-table" id="importPreviewTable">
            <thead>
              <tr>
                <th style="width:66px;">
                  <label style="display:inline-flex;align-items:center;gap:4px;cursor:pointer;">
                    <input type="checkbox" id="chkToggleVisibleRows" aria-label="全选或取消当前列表行" ${allVisibleSelected ? 'checked' : ''} />
                    <span>选择</span>
                  </label>
                </th>
                <th style="width:124px;">日期</th>
                <th style="width:112px;">金额</th>
                <th>用途</th>
                <th style="width:186px;">分类</th>
                <th style="width:156px;">状态</th>
              </tr>
            </thead>
            <tbody>
              ${visibleRows.map((row) => renderPreviewRowAndDetail(row, catMap, imp, app.state.data.categories, effectiveAi)).join('')}
            </tbody>
          </table>
        </div>

        <div style="display:flex;align-items:center;justify-content:space-between;padding-top:4px;">
          <button type="button" class="btn" id="btnBackStep2">上一步：确认导入信息</button>
          <div style="display:flex;align-items:center;gap:12px;">
            <span style="font-size:12.5px;color:var(--text-secondary);">
              将导入已选有效记录 <strong class="num">${selectedValidImportCount}</strong> 笔
            </span>
            <button
              type="button"
              class="btn btn-primary"
              id="btnCommitImport"
              ${(unresolvedCount > 0 || selectedInvalidCount > 0 || selectedValidImportCount === 0) ? 'disabled' : ''}
            >
              ${unresolvedCount > 0
                ? `提交导入（剩余 ${unresolvedCount} 项待处理）`
                : selectedInvalidCount > 0
                  ? `请先修正或跳过已选无效行 (${selectedInvalidCount})`
                  : selectedValidImportCount === 0
                    ? '没有已选有效导入行'
                    : `确认提交导入 (${selectedValidImportCount} 笔)`}
            </button>
          </div>
        </div>
      </div>
    `;

    bindStep3Events(container, imp, visibleRows, eligibleMasterRows, effectiveAi);
  }

  function renderPreviewRowAndDetail(row, catMap, imp, allCategories, effectiveAi) {
    const isDetailOpen = imp.expandedDetailRowIds.includes(row.rowId);
    const pendingHandle = isPendingHandleRow(row);
    const rowCls = row.isInvalid
      ? 'row-invalid'
      : pendingHandle
        ? 'row-conflict'
        : row.isDuplicate
          ? 'row-duplicate'
          : '';

    const compatibleCats = allCategories.filter(
      (c) => c.enabled && Domain.isCategoryCompatible(c, row.type)
    );

    const fileCat = row.fileCategoryId ? catMap.get(row.fileCategoryId) : null;
    const aiCat = row.aiCategoryId ? catMap.get(row.aiCategoryId) : null;

    let statusHtml = '';
    if (row.isInvalid) {
      statusHtml = `
        <span class="status-badge invalid">${row.explicitlySkippedInvalid ? '无效 · 已跳过' : '! 无效'}</span>
        <div style="font-size:11px;color:var(--error);margin-top:2px;">${Domain.escapeHtml(row.invalidReason)}</div>
      `;
    } else if (pendingHandle) {
      statusHtml = `
        <span class="status-badge conflict">待处理</span>
        <div style="font-size:11px;color:var(--warning);margin-top:2px;">${row.decisionState === 'CONFLICT' ? '文件与AI冲突' : '需指定分类'}</div>
      `;
    } else if (row.isDuplicate) {
      statusHtml = `
        <span class="status-badge duplicate">${row.selected ? '保留重复' : '疑似重复'}</span>
        <div style="font-size:11px;color:var(--text-tertiary);margin-top:2px;">${row.selected ? '将写入账本' : '默认跳过'}</div>
      `;
    } else if (row.userConfirmedCategory) {
      statusHtml = `<span class="status-badge valid">✓ 已确认</span>`;
    } else {
      statusHtml = `<span class="status-badge valid">✓ ${Domain.escapeHtml(row.decisionNote || '有效')}</span>`;
    }

    const detailTr = isDetailOpen ? `
      <tr class="import-detail-row" data-detail-for="${row.rowId}">
        <td colspan="6">
          <div class="import-detail-grid">
            <div>
              <span style="color:var(--text-tertiary);">收支方向：</span>
              <strong style="color:${row.type === 'INCOME' ? 'var(--income)' : 'var(--expense)'};">${row.type === 'INCOME' ? '收入' : '支出'}</strong>
            </div>
            <div>
              <span style="color:var(--text-tertiary);">具体时间：</span>
              <span class="num">${row.timeStr ? Domain.escapeHtml(row.timeStr) : '未记录时间（仅日期）'}</span>
            </div>
            <div>
              <span style="color:var(--text-tertiary);">支付方式：</span>
              <span>${Domain.escapeHtml(row.paymentMethod === 'ALIPAY' ? '支付宝' : row.paymentMethod === 'WECHAT' ? '微信' : row.paymentMethod || '未指定')}</span>
            </div>
            <div>
              <span style="color:var(--text-tertiary);">备注：</span>
              <span>${row.note ? Domain.escapeHtml(row.note) : '无'}</span>
            </div>
            <div style="grid-column:span 2;">
              <span style="color:var(--text-tertiary);">分类来源对比：</span>
              <span>文件原分类“${Domain.escapeHtml(row.fileCategoryName || '无')}”${effectiveAi ? ` / AI 候选“${Domain.escapeHtml(aiCat?.name || '无判断')}”` : ''}</span>
            </div>
            <div style="grid-column:span 2;">
              <span style="color:var(--text-tertiary);">原始行 #${row.rowNumber}：</span>
              <code style="font-size:11.5px;">${Domain.escapeHtml((row.rawCells || []).join(' | '))}</code>
            </div>
          </div>
        </td>
      </tr>
    ` : '';

    return `
      <tr class="${rowCls}" data-row-id="${row.rowId}">
        <td>
          <input
            type="checkbox"
            data-row-chk="${row.rowId}"
            ${row.selected ? 'checked' : ''}
            aria-label="选择第 ${row.rowNumber} 行"
          />
        </td>
        <td>
          <input
            type="text"
            class="inline-table-input num ${row.isInvalid && (!Domain.parseYmd(row.dateStr) || row.dateStr > DEMO_TODAY) ? 'input-error' : ''}"
            data-edit-field="dateStr"
            data-row="${row.rowId}"
            value="${Domain.escapeHtml(row.dateStr)}"
            aria-label="第 ${row.rowNumber} 行日期"
          />
        </td>
        <td>
          <div style="display:flex;align-items:center;gap:4px;">
            <span class="num" style="font-weight:600;color:${row.type === 'INCOME' ? 'var(--income)' : 'var(--expense)'};">${row.type === 'INCOME' ? '+' : '-'}</span>
            <input
              type="text"
              class="inline-table-input num ${row.isInvalid && !Domain.parseAmountToCent(row.amountText).ok ? 'input-error' : ''}"
              data-edit-field="amountText"
              data-row="${row.rowId}"
              value="${Domain.escapeHtml(row.amountText)}"
              aria-label="第 ${row.rowNumber} 行金额"
            />
          </div>
        </td>
        <td>
          <div style="display:flex;align-items:center;gap:6px;">
            <input
              type="text"
              class="inline-table-input"
              data-edit-field="purpose"
              data-row="${row.rowId}"
              value="${Domain.escapeHtml(row.purpose)}"
              aria-label="第 ${row.rowNumber} 行用途"
            />
            <button
              type="button"
              class="link-btn"
              data-toggle-detail="${row.rowId}"
              aria-expanded="${isDetailOpen}"
              style="flex-shrink:0;font-size:12px;padding:2px 6px;"
            >${isDetailOpen ? '收起' : '详情'}</button>
          </div>
        </td>
        <td>
          <select class="inline-table-input" data-edit-cat-row="${row.rowId}" aria-label="第 ${row.rowNumber} 行分类">
            <option value="" ${!row.selectedCategoryId ? 'selected' : ''}>— 请选择分类 —</option>
            ${compatibleCats.map((c) => `<option value="${c.id}" ${row.selectedCategoryId === c.id ? 'selected' : ''}>${Domain.escapeHtml(c.name)}</option>`).join('')}
          </select>
          ${!row.isInvalid && row.decisionState === 'CONFLICT' ? `
            <div style="display:flex;flex-wrap:wrap;gap:4px;margin-top:4px;">
              ${fileCat ? `<button type="button" class="ai-sample-chip" style="height:22px;font-size:11px;" data-quick-resolve="${row.rowId}:${fileCat.id}">文件：${Domain.escapeHtml(fileCat.name)}</button>` : ''}
              ${effectiveAi && aiCat ? `<button type="button" class="ai-sample-chip" style="height:22px;font-size:11px;border-color:var(--brand-border);color:var(--brand);" data-quick-resolve="${row.rowId}:${aiCat.id}">AI：${Domain.escapeHtml(aiCat.name)}</button>` : ''}
            </div>
          ` : ''}
        </td>
        <td>${statusHtml}</td>
      </tr>
      ${detailTr}
    `;
  }

  function revalidateAllPreviewRows(imp, effectiveAi) {
    const app = window.StarFlow.App;
    const existingFingerprints = new Set(
      app.state.data.bills.map(
        (b) => `${b.type}|${Domain.getBillDateStr(b)}|${b.amountCent}|${String(b.merchantOrPurpose || '').trim().toLowerCase()}`
      )
    );
    const seenInFile = new Set();
    for (const row of imp.previewRows) {
      Domain.revalidateImportRow(row, {
        categories: app.state.data.categories,
        existingFingerprints,
        seenInFile,
        aiEnabled: effectiveAi,
        preserveSelection: true
      });
    }
  }

  function bindStep3Events(container, imp, visibleRows, eligibleMasterRows, effectiveAi) {
    const app = window.StarFlow.App;

    container.querySelectorAll('#importPreviewFilterSeg .seg-btn').forEach((btn) => {
      btn.onclick = () => {
        imp.statusFilter = btn.dataset.sf;
        renderImportPage();
      };
    });

    const masterChk = container.querySelector('#chkToggleVisibleRows');
    if (masterChk) {
      masterChk.onchange = () => {
        for (const r of eligibleMasterRows) {
          r.selected = masterChk.checked;
        }
        renderImportPage();
      };
    }

    container.querySelectorAll('[data-row-chk]').forEach((chk) => {
      chk.onchange = () => {
        const row = imp.previewRows.find((r) => r.rowId === chk.dataset.rowChk);
        if (!row) return;
        row.selected = chk.checked;
        renderImportPage();
      };
    });

    container.querySelectorAll('[data-toggle-detail]').forEach((btn) => {
      btn.onclick = () => {
        const rid = btn.dataset.toggleDetail;
        if (imp.expandedDetailRowIds.includes(rid)) {
          imp.expandedDetailRowIds = imp.expandedDetailRowIds.filter((id) => id !== rid);
        } else {
          imp.expandedDetailRowIds.push(rid);
        }
        renderImportPage();
      };
    });

    // 内联修正错误日期、金额和用途
    container.querySelectorAll('[data-edit-field]').forEach((inp) => {
      const commitField = () => {
        const row = imp.previewRows.find((r) => r.rowId === inp.dataset.row);
        if (!row) return;
        const field = inp.dataset.editField;
        if (row[field] === inp.value) return;
        row[field] = inp.value;
        const wasInvalid = row.isInvalid;
        revalidateAllPreviewRows(imp, effectiveAi);
        if (wasInvalid && !row.isInvalid && !row.isDuplicate) {
          row.selected = true;
          row.explicitlySkippedInvalid = false;
        }
        renderImportPage();
      };
      inp.addEventListener('change', commitField);
    });

    // 单行分类修改与快捷候选决策
    container.querySelectorAll('[data-edit-cat-row]').forEach((sel) => {
      sel.onchange = () => {
        const row = imp.previewRows.find((r) => r.rowId === sel.dataset.editCatRow);
        if (!row) return;
        if (sel.value) {
          row.selectedCategoryId = sel.value;
          row.decisionState = 'RESOLVED';
          row.userConfirmedCategory = true;
        } else {
          row.selectedCategoryId = null;
          row.decisionState = 'PENDING';
          row.userConfirmedCategory = false;
        }
        renderImportPage();
      };
    });

    container.querySelectorAll('[data-quick-resolve]').forEach((btn) => {
      btn.onclick = () => {
        const [rid, cid] = btn.dataset.quickResolve.split(':');
        const row = imp.previewRows.find((r) => r.rowId === rid);
        if (!row) return;
        row.selectedCategoryId = cid;
        row.decisionState = 'RESOLVED';
        row.userConfirmedCategory = true;
        renderImportPage();
      };
    });

    // 批量决策严格只作用于选中的冲突/待处理行，处理后立即标记为已确认
    const getSelectedConflictRows = () =>
      imp.previewRows.filter((r) => r.selected && isPendingHandleRow(r));

    container.querySelector('#btnBatchUseFile')?.addEventListener('click', () => {
      let count = 0;
      for (const r of getSelectedConflictRows()) {
        if (r.fileCategoryId) {
          r.selectedCategoryId = r.fileCategoryId;
          r.decisionState = 'RESOLVED';
          r.userConfirmedCategory = true;
          count++;
        }
      }
      renderImportPage();
      app.showToast(count > 0 ? `已对 ${count} 项选中冲突采用文件分类并标记为已确认` : '选中的待处理行中没有可用的文件分类');
    });

    container.querySelector('#btnBatchUseAi')?.addEventListener('click', () => {
      let count = 0;
      for (const r of getSelectedConflictRows()) {
        if (r.aiCategoryId) {
          r.selectedCategoryId = r.aiCategoryId;
          r.decisionState = 'RESOLVED';
          r.userConfirmedCategory = true;
          count++;
        }
      }
      renderImportPage();
      app.showToast(count > 0 ? `已对 ${count} 项选中冲突采用 AI 分类并标记为已确认` : '选中的待处理行中没有可用的 AI 候选分类');
    });

    container.querySelector('#btnBatchUseDefault')?.addEventListener('click', () => {
      const settings = app.state.data.settings;
      let count = 0;
      for (const r of getSelectedConflictRows()) {
        r.selectedCategoryId = r.type === 'INCOME' ? settings.defaultIncomeCategoryId : settings.defaultExpenseCategoryId;
        r.decisionState = 'RESOLVED';
        r.userConfirmedCategory = true;
        count++;
      }
      renderImportPage();
      app.showToast(`已对 ${count} 项选中待处理行应用默认分类并标记为已确认`);
    });

    container.querySelector('#btnBatchPickOtherCat')?.addEventListener('click', (e) => {
      openBatchCategoryPickerModal(imp, e.currentTarget);
    });

    container.querySelector('#btnBatchSkipInvalid')?.addEventListener('click', () => {
      const checkedInvalids = imp.previewRows.filter((r) => r.isInvalid && r.selected);
      const targets = checkedInvalids.length > 0
        ? checkedInvalids
        : imp.previewRows.filter((r) => r.isInvalid);
      for (const r of targets) {
        r.selected = false;
        r.explicitlySkippedInvalid = true;
      }
      renderImportPage();
      app.showToast(`已标记跳过 ${targets.length} 条无效记录`);
    });

    container.querySelector('#btnBackStep2').onclick = () => {
      imp.step = 2;
      renderImportPage();
    };

    container.querySelector('#btnCommitImport').onclick = () => commitImportBatch(imp);
  }

  function openBatchCategoryPickerModal(imp, triggerEl) {
    const app = window.StarFlow.App;
    let chosenCatId = app.state.data.settings.defaultExpenseCategoryId;
    let pickerInst = null;

    Components.openModal({
      sizeClass: 'modal-sm',
      triggerEl,
      html: `
        <div class="modal-header">
          <h3 class="modal-title">批量指定其他分类</h3>
          <button type="button" class="icon-btn" id="btnBatchCatCancelX" aria-label="关闭">${icon('close')}</button>
        </div>
        <div class="modal-body" style="min-height:240px;">
          <p style="margin:0 0 10px;font-size:13px;color:var(--text-secondary);">为当前选中的冲突/待处理行统一指定分类并立即标记为已确认：</p>
          <div id="batchCatPickerMount"></div>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn" id="btnBatchCatCancel">取消</button>
          <button type="button" class="btn btn-primary" id="btnBatchCatApply">应用分类</button>
        </div>
      `,
      onRequestClose: () => {
        pickerInst?.destroy();
        Components.closeModal(true);
      },
      onMount(dialog) {
        pickerInst = Components.mountCategorySelector(dialog.querySelector('#batchCatPickerMount'), {
          getBillType: () => 'ALL',
          multiple: false,
          allowCreate: false,
          initialSelectedIds: [chosenCatId],
          onChange(cid) {
            chosenCatId = cid;
          }
        });

        const closeFn = () => {
          pickerInst?.destroy();
          Components.closeModal(true);
        };
        dialog.querySelector('#btnBatchCatCancelX').onclick = closeFn;
        dialog.querySelector('#btnBatchCatCancel').onclick = closeFn;
        dialog.querySelector('#btnBatchCatApply').onclick = () => {
          const targetCat = app.state.data.categories.find((c) => c.id === chosenCatId);
          if (!targetCat) return;
          let updated = 0;
          for (const r of imp.previewRows) {
            if (r.selected && isPendingHandleRow(r) && Domain.isCategoryCompatible(targetCat, r.type)) {
              r.selectedCategoryId = targetCat.id;
              r.decisionState = 'RESOLVED';
              r.userConfirmedCategory = true;
              updated++;
            }
          }
          closeFn();
          renderImportPage();
          app.showToast(`已将 ${updated} 项选中冲突行指定为“${targetCat.name}”并标记为已确认`);
        };
      }
    });
  }

  /* ==========================================================================
     阶段 4：提交结果（严格满足 总行数 = 成功 + 跳过 + 无效）
     ========================================================================== */

  function commitImportBatch(imp) {
    const app = window.StarFlow.App;

    if (app.state.demoState === 'import_failed' || app.state.demoState === 'save_failed') {
      imp.commitError = '导入提交失败：模拟磁盘写入异常，未产生部分账单，当前预览与已确认状态已完整保留。';
      renderImportPage();
      return;
    }

    const totalRows = imp.previewRows.length;
    const invalidRowsList = imp.previewRows.filter((r) => r.isInvalid);
    const acceptedRowsList = imp.previewRows.filter((r) => !r.isInvalid && r.selected);
    const skippedValidList = imp.previewRows.filter((r) => !r.isInvalid && !r.selected);

    const duplicateSkippedCount = skippedValidList.filter((r) => r.isDuplicate).length;
    const retainedDuplicateCount = acceptedRowsList.filter((r) => r.isDuplicate).length;

    const batchId = `BATCH-20261130-${String(app.state.data.importBatches.length + 1).padStart(3, '0')}`;
    const importedAt = `${DEMO_TODAY}T14:50:00`;
    const settings = app.state.data.settings;

    const newBills = acceptedRowsList.map((r, i) => {
      const catId = r.selectedCategoryId ||
        (r.type === 'INCOME' ? settings.defaultIncomeCategoryId : settings.defaultExpenseCategoryId);
      const timePrecision = r.timeStr ? 'SECOND' : 'DATE';
      const occurredAt = r.timeStr ? `${r.dateStr}T${r.timeStr}:00` : `${r.dateStr}T00:00:00`;
      return {
        id: `bill-imp-${Date.now()}-${i}`,
        amountCent: r.amountCent,
        type: r.type,
        occurredAt,
        timePrecision,
        merchantOrPurpose: r.purpose.trim(),
        categoryId: catId,
        tagIds: [],
        paymentMethod: r.paymentMethod || (imp.platform === 'ALIPAY' ? 'ALIPAY' : 'WECHAT'),
        note: r.note || '',
        source: imp.platform,
        importBatchId: batchId,
        createdAt: importedAt,
        updatedAt: importedAt
      };
    });

    const batchRecord = {
      id: batchId,
      platform: imp.platform,
      fileName: imp.selectedFile.fileName,
      fileType: 'CSV',
      importedAt,
      totalRows,
      acceptedRows: acceptedRowsList.length,
      duplicateRows: duplicateSkippedCount + retainedDuplicateCount,
      invalidRows: invalidRowsList.length,
      skippedRows: skippedValidList.length,
      retainedDuplicateCount,
      duplicateSkippedCount,
      status: (invalidRowsList.length === 0 && skippedValidList.length === 0) ? 'SUCCESS' : 'PARTIAL'
    };

    app.state.data.bills.unshift(...newBills);
    app.state.data.importBatches.unshift(batchRecord);

    imp.previewRows = [];
    imp.resultSummary = batchRecord;
    imp.step = 4;
    renderImportPage();
    app.showToast(`导入完成：成功写入 ${batchRecord.acceptedRows} 笔账单`);
  }

  function renderStep4Result(container, imp) {
    const app = window.StarFlow.App;
    const res = imp.resultSummary;
    if (!res) return;

    container.innerHTML = `
      <div class="surface-card" style="padding:28px 28px;display:flex;flex-direction:column;gap:20px;">
        <div style="display:flex;align-items:center;gap:14px;">
          <div style="width:48px;height:48px;border-radius:15px;background:var(--income-soft);color:var(--income);display:flex;align-items:center;justify-content:center;">
            ${icon('check')}
          </div>
          <div>
            <h2 style="margin:0;font-size:20px;font-weight:600;">导入完成</h2>
            <div class="num" style="font-size:13px;color:var(--text-secondary);margin-top:3px;">
              文件：<strong>${Domain.escapeHtml(res.fileName)}</strong> · 来源：${res.platform === 'ALIPAY' ? '支付宝' : '微信'} · 批次：<code>${Domain.escapeHtml(res.id)}</code>
            </div>
          </div>
        </div>

        <div style="display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:12px;">
          <div class="rail-card" style="box-shadow:none;">
            <div class="overview-stat-label">成功写入</div>
            <div class="overview-stat-value" style="color:var(--income);">${res.acceptedRows} <span style="font-size:13px;font-weight:500;">笔</span></div>
          </div>
          <div class="rail-card" style="box-shadow:none;">
            <div class="overview-stat-label">疑似重复跳过 / 总跳过</div>
            <div class="overview-stat-value">${res.duplicateSkippedCount} / ${res.skippedRows} <span style="font-size:13px;font-weight:500;">笔</span></div>
          </div>
          <div class="rail-card" style="box-shadow:none;">
            <div class="overview-stat-label">无效行跳过</div>
            <div class="overview-stat-value" style="color:var(--expense);">${res.invalidRows} <span style="font-size:13px;font-weight:500;">笔</span></div>
          </div>
          <div class="rail-card" style="box-shadow:none;">
            <div class="overview-stat-label">用户保留重复</div>
            <div class="overview-stat-value" style="color:var(--brand);">${res.retainedDuplicateCount} <span style="font-size:13px;font-weight:500;">笔</span></div>
          </div>
        </div>

        <div class="inline-banner info num">
          <span>计数校验通过：总行数 <strong>${res.totalRows}</strong> = 成功写入 <strong>${res.acceptedRows}</strong> + 跳过合法行 <strong>${res.skippedRows}</strong> + 无效行跳过 <strong>${res.invalidRows}</strong></span>
        </div>

        <div style="display:flex;align-items:center;justify-content:flex-end;gap:10px;">
          <button type="button" class="btn" id="btnImportAgain">继续导入</button>
          <button type="button" class="btn" id="btnBackBillsPlain">返回账单详细</button>
          <button type="button" class="btn btn-primary" id="btnViewImportedBatch">查看导入批次</button>
        </div>
      </div>
    `;

    container.querySelector('#btnImportAgain').onclick = () => {
      app.state.importState = createInitialImportState(app.state.prefs.importAiEnabled);
      renderImportPage();
    };

    container.querySelector('#btnBackBillsPlain').onclick = () => {
      app.state.billsView.query.importBatchId = null;
      app.navigateTo('BILLS');
    };

    container.querySelector('#btnViewImportedBatch').onclick = () => {
      const bv = app.state.billsView;
      bv.outerRange = null;
      bv.granularityOverride = null;
      bv.selection = { kind: 'NONE' };
      bv.query = {
        types: [],
        categoryIds: [],
        tagIds: [],
        keyword: '',
        importBatchId: res.id
      };
      const batchBills = app.state.data.bills.filter((b) => b.importBatchId === res.id);
      if (batchBills.length > 0) {
        const sorted = Domain.sortBills(batchBills, 'occurredDesc');
        bv.anchorDate = Domain.getBillDateStr(sorted[0]);
      }
      app.navigateTo('BILLS');
    };
  }

  window.StarFlow.PageImport = {
    createInitialImportState,
    loadConflictShowcaseIntoImport,
    renderImportPage
  };
})();
