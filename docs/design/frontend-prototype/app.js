/* ==========================================================================
   星记 StarFlow — 全局应用控制器与状态协调中心
   包含：本地演示偏好持久化、导航与草稿离开拦截、顶部 AI 输入带、返回上下文恢复、
         演示状态切换器（支持 URL 参数与右上菜单）、全局 Esc 与无障碍焦点管理
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};
  const { icon } = window.StarFlow.Icons;
  const { DEMO_TODAY, PAYMENT_METHODS, DEMO_STATES, cloneInitialData } = window.StarFlow.MockData;
  const Domain = window.StarFlow.Domain;
  const Components = window.StarFlow.Components;
  const PageEntry = window.StarFlow.PageEntry;
  const PageBills = window.StarFlow.PageBills;
  const PageImport = window.StarFlow.PageImport;

  // 仅保存明确的界面演示偏好（侧栏折叠、导入会话 AI 开关），绝不持久化敏感账单
  const PREFS_STORAGE_KEY = 'starflow_demo_ui_prefs_v1';

  function loadDemoPreferences() {
    try {
      const raw = window.localStorage.getItem(PREFS_STORAGE_KEY);
      if (!raw) return { sidebarCollapsed: false, importAiEnabled: false };
      const parsed = JSON.parse(raw);
      return {
        sidebarCollapsed: Boolean(parsed.sidebarCollapsed),
        importAiEnabled: Boolean(parsed.importAiEnabled)
      };
    } catch (_) {
      return { sidebarCollapsed: false, importAiEnabled: false };
    }
  }

  function persistDemoPreferences(prefs) {
    try {
      window.localStorage.setItem(PREFS_STORAGE_KEY, JSON.stringify({
        sidebarCollapsed: Boolean(prefs.sidebarCollapsed),
        importAiEnabled: Boolean(prefs.importAiEnabled)
      }));
    } catch (_) {
      // file:// 受限隐私模式下忽略存储异常
    }
  }

  const initialPrefs = loadDemoPreferences();
  const initialData = cloneInitialData();

  const App = {
    state: {
      demoState: 'normal',
      route: 'ENTRY', // ENTRY | BILLS | IMPORT
      prefs: initialPrefs,
      data: initialData,
      backupBillsForEmptyDemo: null,
      entryForm: PageEntry.createEmptyEntryForm(initialData.settings.defaultExpenseCategoryId),
      entryErrors: {},
      entryWarnMessage: '',
      entryDirty: false,
      entryStatus: { kind: 'unsaved' },
      savedDraft: null,
      billsView: PageBills.createInitialBillsViewState(),
      importState: PageImport.createInitialImportState(initialPrefs.importAiEnabled),
      returnContext: null,
      dismissedDisabledRefBanner: false,
      aiParsedCandidate: null
    },

    saveDemoPreference(key, val) {
      this.state.prefs[key] = val;
      persistDemoPreferences(this.state.prefs);
    },

    init() {
      this.hydrateStaticIcons();
      this.bindWindowChrome();
      this.bindSidebarNav();
      this.applySidebarCollapsedVisual();
      this.bindDemoStateSwitcher();
      this.bindGlobalKeyboard();

      // 检查 URL 参数 ?demoState=...
      const params = new URLSearchParams(window.location.search);
      const urlDemoState = params.get('demoState');
      const validState = DEMO_STATES.find((s) => s.id === urlDemoState);
      if (validState) {
        this.applyDemoState(validState.id, false);
      } else {
        this.renderCurrentRoute();
        this.updateDisabledRefBanner();
      }
    },

    hydrateStaticIcons() {
      document.querySelectorAll('[data-icon]').forEach((el) => {
        el.innerHTML = icon(el.dataset.icon);
      });
    },

    applySidebarCollapsedVisual() {
      const sidebar = document.getElementById('globalSidebar');
      const btn = document.getElementById('sidebarToggleBtn');
      const collapsed = Boolean(this.state.prefs.sidebarCollapsed);
      sidebar.classList.toggle('collapsed', collapsed);
      btn.innerHTML = icon(collapsed ? 'sidebarExpand' : 'sidebarCollapse');
      btn.title = collapsed ? '展开左侧导航' : '折叠左侧导航';
      btn.setAttribute('aria-label', btn.title);
      if (!collapsed) {
        this.closeSidebarAiFlyout?.(true);
      }
    },

    bindWindowChrome() {
      const winEl = document.getElementById('appWindow');
      const titlebar = document.getElementById('winTitlebar');

      const toggleMaximizeFrame = () => {
        winEl.classList.toggle('framed-mode');
      };

      titlebar.addEventListener('dblclick', (e) => {
        if (e.target.closest('button') || e.target.closest('.demo-switcher-wrap')) return;
        toggleMaximizeFrame();
      });

      document.getElementById('btnWinMin').onclick = () => {
        this.showToast('窗口最小化按钮演示（Windows 桌面版将最小化到任务栏）');
      };

      document.getElementById('btnWinMax').onclick = toggleMaximizeFrame;

      document.getElementById('btnWinClose').onclick = (e) => {
        this.guardEntryDraftBeforeAction(() => {
          this.showToast('受控退出检查通过（正式桌面版将等待写入完成后关闭窗口）');
        }, e.currentTarget);
      };
    },

    bindSidebarNav() {
      const sidebar = document.getElementById('globalSidebar');
      const aiBtn = document.getElementById('navAiPlaceholder');
      const aiFlyout = document.getElementById('sidebarAiFlyout');

      let aiEnterTimer = null;
      let aiLeaveTimer = null;
      let aiPinned = false;

      const clearAiTimers = () => {
        if (aiEnterTimer) {
          clearTimeout(aiEnterTimer);
          aiEnterTimer = null;
        }
        if (aiLeaveTimer) {
          clearTimeout(aiLeaveTimer);
          aiLeaveTimer = null;
        }
      };

      const positionAiFlyout = () => {
        if (!aiBtn || !aiFlyout) return;
        const sbRect = sidebar.getBoundingClientRect();
        const btnRect = aiBtn.getBoundingClientRect();
        aiFlyout.style.left = `${Math.round(sbRect.right + 10)}px`;
        aiFlyout.style.top = 'auto';
        const bottomOffset = Math.max(14, Math.round(window.innerHeight - btnRect.bottom));
        aiFlyout.style.bottom = `${bottomOffset}px`;
      };

      window.addEventListener('resize', () => {
        if (this.isSidebarAiFlyoutOpen?.()) {
          positionAiFlyout();
        }
      });

      this.openSidebarAiFlyout = () => {
        if (!this.state.prefs.sidebarCollapsed || !aiFlyout) return;
        aiFlyout.classList.remove('closing', 'hidden');
        aiBtn.setAttribute('aria-expanded', 'true');
        positionAiFlyout();
      };

      this.closeSidebarAiFlyout = (immediate = false) => {
        clearAiTimers();
        aiPinned = false;
        if (!aiFlyout || aiFlyout.classList.contains('hidden')) return;
        aiBtn?.setAttribute('aria-expanded', 'false');
        if (immediate) {
          aiFlyout.classList.remove('closing');
          aiFlyout.classList.add('hidden');
          return;
        }
        aiFlyout.classList.add('closing');
        setTimeout(() => {
          if (!aiPinned && aiBtn?.getAttribute('aria-expanded') === 'false') {
            aiFlyout.classList.remove('closing');
            aiFlyout.classList.add('hidden');
          }
        }, 140);
      };

      this.isSidebarAiFlyoutOpen = () => {
        return Boolean(aiFlyout && !aiFlyout.classList.contains('hidden'));
      };

      document.getElementById('sidebarToggleBtn').onclick = () => {
        const mainStage = document.getElementById('mainStage');
        const entryFormScroll = document.getElementById('entryFormScroll');
        const prevMainScroll = mainStage ? mainStage.scrollTop : 0;
        const prevEntryScroll = entryFormScroll ? entryFormScroll.scrollTop : 0;

        this.saveDemoPreference('sidebarCollapsed', !this.state.prefs.sidebarCollapsed);
        this.applySidebarCollapsedVisual();

        // 严格保持当前页面、筛选、滚动位置与右侧上下文栏状态不变
        if (mainStage) mainStage.scrollTop = prevMainScroll;
        if (entryFormScroll) entryFormScroll.scrollTop = prevEntryScroll;
        setTimeout(() => {
          PageEntry.repositionRecentOverlayIfOpen?.();
        }, 175);
      };

      document.querySelectorAll('.sidebar-nav .nav-item[data-route]').forEach((btn) => {
        btn.onclick = () => {
          const targetRoute = btn.dataset.route;
          if (targetRoute === this.state.route && this.state.demoState !== 'loading') return;
          this.requestNavigateTo(targetRoute, btn);
        };
      });

      // 折叠态：鼠标进入约 150ms 展开，离开约 200ms 收起；键盘聚焦也可展开；点击可固定展开
      const scheduleEnter = () => {
        if (!this.state.prefs.sidebarCollapsed) return;
        if (aiLeaveTimer) {
          clearTimeout(aiLeaveTimer);
          aiLeaveTimer = null;
        }
        if (this.isSidebarAiFlyoutOpen()) return;
        if (!aiEnterTimer) {
          aiEnterTimer = setTimeout(() => {
            aiEnterTimer = null;
            this.openSidebarAiFlyout();
          }, 150);
        }
      };

      const scheduleLeave = () => {
        if (!this.state.prefs.sidebarCollapsed) return;
        if (aiEnterTimer) {
          clearTimeout(aiEnterTimer);
          aiEnterTimer = null;
        }
        if (aiPinned) return;
        if (aiLeaveTimer) clearTimeout(aiLeaveTimer);
        aiLeaveTimer = setTimeout(() => {
          aiLeaveTimer = null;
          if (!aiPinned) this.closeSidebarAiFlyout(false);
        }, 200);
      };

      aiBtn.addEventListener('mouseenter', scheduleEnter);
      aiBtn.addEventListener('mouseleave', scheduleLeave);
      aiFlyout.addEventListener('mouseenter', () => {
        if (aiLeaveTimer) {
          clearTimeout(aiLeaveTimer);
          aiLeaveTimer = null;
        }
      });
      aiFlyout.addEventListener('mouseleave', scheduleLeave);

      aiBtn.addEventListener('focus', () => {
        if (!this.state.prefs.sidebarCollapsed) return;
        clearAiTimers();
        this.openSidebarAiFlyout();
      });

      aiBtn.addEventListener('blur', (e) => {
        if (!this.state.prefs.sidebarCollapsed || aiPinned) return;
        if (aiFlyout.contains(e.relatedTarget)) return;
        scheduleLeave();
      });

      document.addEventListener('mousedown', (e) => {
        if (this.isSidebarAiFlyoutOpen() && !aiBtn.contains(e.target) && !aiFlyout.contains(e.target)) {
          this.closeSidebarAiFlyout(false);
        }
      });

      // 左侧底部 AI 建议占位（明确说明尚未开放，不伪造建议）
      aiBtn.onclick = (e) => {
        if (this.state.prefs.sidebarCollapsed) {
          clearAiTimers();
          if (this.isSidebarAiFlyoutOpen() && aiPinned) {
            this.closeSidebarAiFlyout(false);
          } else {
            aiPinned = true;
            this.openSidebarAiFlyout();
          }
          return;
        }

        Components.openModal({
          sizeClass: 'modal-sm',
          triggerEl: e.currentTarget,
          html: `
            <div class="modal-header">
              <h3 class="modal-title">AI 建议 · 后续功能</h3>
              <button type="button" class="icon-btn" id="btnAiPlaceholderCloseX" aria-label="关闭">${icon('close')}</button>
            </div>
            <div class="modal-body" style="display:flex;flex-direction:column;gap:10px;">
              <div class="inline-banner info">
                <span>${icon('sparkles')} 当前尚未开放</span>
              </div>
              <p style="margin:0;color:var(--text-secondary);font-size:13.5px;">
                第一版<strong>未接入大模型、不上传本地账单、不展示虚构建议内容</strong>。后续版本将在明确本地隐私边界后再单独设计。
              </p>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn btn-primary" id="btnAiPlaceholderOk">知道了</button>
            </div>
          `,
          onMount(dialog) {
            dialog.querySelector('#btnAiPlaceholderCloseX').onclick = () => Components.closeModal(true);
            dialog.querySelector('#btnAiPlaceholderOk').onclick = () => Components.closeModal(true);
          }
        });
      };
    },

    /**
     * 离开记一笔页面或关闭窗口时：若存在当前未保存输入或已存草稿，按规格 6.4 弹出“是否保存草稿”（仅“保存”“不保存”，关闭弹窗=取消离开）
     */
    guardEntryDraftBeforeAction(proceedFn, triggerEl) {
      if (this.state.route !== 'ENTRY') {
        proceedFn();
        return;
      }
      const hasInput = PageEntry.hasMeaningfulFormInput(this.state.entryForm);
      const hasSaved = Boolean(this.state.savedDraft);
      if (!hasInput && !hasSaved) {
        proceedFn();
        return;
      }

      Components.openModal({
        sizeClass: 'modal-sm',
        triggerEl,
        html: `
          <div class="modal-header">
            <h3 class="modal-title">是否保存草稿</h3>
            <button type="button" class="icon-btn" id="btnDraftGuardCancelX" aria-label="取消离开并留在当前页">${icon('close')}</button>
          </div>
          <div class="modal-body" style="display:flex;flex-direction:column;gap:10px;">
            <p style="margin:0;font-size:13.5px;color:var(--text-secondary);">
              当前“记一笔”存在未提交的填写内容或已暂存草稿。请选择保存草稿后离开，或不保存并清理草稿（关闭此提示将取消离开）。
            </p>
            <div id="draftGuardErr" class="field-error-msg hidden"></div>
          </div>
          <div class="modal-footer">
            <button type="button" class="btn btn-danger" id="btnDraftDontSave">不保存</button>
            <button type="button" class="btn btn-primary" id="btnDraftDoSave">保存</button>
          </div>
        `,
        onMount: (dialog) => {
          const errEl = dialog.querySelector('#draftGuardErr');
          dialog.querySelector('#btnDraftGuardCancelX').onclick = () => {
            // 关闭弹窗等同取消离开，不改变草稿或表单
            Components.closeModal(true);
          };

          dialog.querySelector('#btnDraftDoSave').onclick = () => {
            if (this.state.demoState === 'save_failed') {
              errEl.textContent = '草稿保存失败：当前处于“保存失败”演示态，已阻止离开并保留全部输入。';
              errEl.classList.remove('hidden');
              return;
            }
            const tStr = PageEntry.formatCurrentDemoClock();
            this.state.savedDraft = {
              savedTime: tStr,
              form: JSON.parse(JSON.stringify(this.state.entryForm))
            };
            this.state.entryDirty = false;
            this.state.entryStatus = { kind: 'draft-saved', time: tStr };
            Components.closeModal(false);
            proceedFn();
          };

          dialog.querySelector('#btnDraftDontSave').onclick = () => {
            if (this.state.demoState === 'save_failed') {
              errEl.textContent = '草稿清理失败：模拟存储异常，已阻止离开并保留当前输入。';
              errEl.classList.remove('hidden');
              return;
            }
            this.state.savedDraft = null;
            this.state.entryForm = PageEntry.createEmptyEntryForm(this.state.data.settings.defaultExpenseCategoryId);
            this.state.entryDirty = false;
            this.state.entryErrors = {};
            this.state.entryStatus = { kind: 'unsaved' };
            Components.closeModal(false);
            proceedFn();
          };
        }
      });
    },

    requestNavigateTo(targetRoute, triggerEl) {
      this.guardEntryDraftBeforeAction(() => {
        this.state.returnContext = null;
        this.navigateTo(targetRoute);
      }, triggerEl);
    },

    navigateTo(targetRoute) {
      Components.closePopover(false);
      PageEntry.closeRecentInplaceOverlay(false);
      PageEntry.closeEntryAiPanel?.();

      this.state.route = targetRoute;

      document.querySelectorAll('.sidebar-nav .nav-item[data-route]').forEach((btn) => {
        const active = btn.dataset.route === targetRoute;
        btn.classList.toggle('active', active);
        if (active) btn.setAttribute('aria-current', 'page');
        else btn.removeAttribute('aria-current');
      });

      this.renderCurrentRoute();
    },

    renderCurrentRoute() {
      const mainStage = document.getElementById('mainStage');
      const loadingEl = document.getElementById('loadingStage');
      const entryEl = document.getElementById('pageEntry');
      const billsEl = document.getElementById('pageBills');
      const importEl = document.getElementById('pageImport');
      const dateRailRoot = document.getElementById('pageDateRailRoot');

      if (mainStage) {
        mainStage.dataset.activeRoute = this.state.demoState === 'loading' ? 'LOADING' : this.state.route;
      }

      document.querySelectorAll('.sidebar-nav .nav-item[data-route]').forEach((btn) => {
        const active = btn.dataset.route === this.state.route;
        btn.classList.toggle('active', active);
        if (active) btn.setAttribute('aria-current', 'page');
        else btn.removeAttribute('aria-current');
      });

      this.renderReturnContextBar();

      if (this.state.demoState === 'loading') {
        entryEl.classList.add('hidden');
        billsEl.classList.add('hidden');
        importEl.classList.add('hidden');
        if (dateRailRoot) dateRailRoot.innerHTML = '';
        loadingEl.innerHTML = `
          <div class="inline-banner info">
            <span>正在演示“加载中”状态骨架界面（本地原型无真实异步阻塞，点击右侧按钮可立即退出加载状态）</span>
            <button type="button" class="btn btn-sm btn-primary" id="btnExitLoadingDemo">退出加载状态</button>
          </div>
          <div class="skeleton-block" style="height:48px;width:280px;"></div>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:16px;">
            <div class="skeleton-block" style="height:190px;"></div>
            <div class="skeleton-block" style="height:190px;"></div>
          </div>
          <div class="skeleton-block" style="height:260px;"></div>
        `;
        loadingEl.classList.remove('hidden');
        loadingEl.querySelector('#btnExitLoadingDemo').onclick = () => {
          this.applyDemoState('normal', true);
        };
        return;
      }

      loadingEl.classList.add('hidden');

      entryEl.classList.toggle('hidden', this.state.route !== 'ENTRY');
      billsEl.classList.toggle('hidden', this.state.route !== 'BILLS');
      importEl.classList.toggle('hidden', this.state.route !== 'IMPORT');

      if (this.state.route !== 'BILLS' && dateRailRoot) {
        dateRailRoot.innerHTML = '';
      }

      if (this.state.route === 'ENTRY') {
        PageEntry.renderEntryPage();
      } else if (this.state.route === 'BILLS') {
        PageBills.renderBillsPage(false);
      } else if (this.state.route === 'IMPORT') {
        PageImport.renderImportPage();
      }
    },

    /* ==========================================================================
       跨页跳转与 NavigationReturnContext 上下文恢复（记一笔最近账单 ↔ 账单详细）
       ========================================================================== */

    jumpFromRecentToBills(billId, openEditImmediately = false) {
      const targetBill = this.state.data.bills.find((b) => b.id === billId);
      if (!targetBill) return;

      const entryFormScroll = document.getElementById('entryFormScroll');
      this.state.returnContext = {
        sourcePage: 'ENTRY',
        scrollPosition: entryFormScroll ? entryFormScroll.scrollTop : 0,
        expandedBillId: billId
      };

      const billDate = Domain.getBillDateStr(targetBill);
      const bv = this.state.billsView;
      bv.anchorDate = billDate;
      bv.selection = { kind: 'NONE' };
      // 若当前外层范围排除了该账单，自动扩展/重置外层范围以便展示目标账单
      if (bv.outerRange && (billDate < bv.outerRange.start || billDate > bv.outerRange.end)) {
        bv.outerRange = null;
        bv.granularityOverride = null;
      }

      this.navigateTo('BILLS');
      PageBills.highlightAndScrollToBill(billId);

      if (openEditImmediately) {
        setTimeout(() => {
          const editBtn = document.querySelector(`[data-edit-bill="${billId}"]`);
          PageBills.openEditBillModal(billId, editBtn);
        }, 80);
      }
    },

    renderReturnContextBar() {
      const bar = document.getElementById('returnContextBar');
      if (!bar) return;
      const rc = this.state.returnContext;
      if (!rc || this.state.route === rc.sourcePage) {
        bar.classList.add('hidden');
        bar.innerHTML = '';
        return;
      }

      bar.innerHTML = `
        <span>您刚从“记一笔 · 最近账单”跳转至此，返回后将自动恢复原表单滚动位置与该笔账单展开浮层。</span>
        <button type="button" class="btn btn-sm btn-soft" id="btnRestoreReturnContext">← 返回记一笔并恢复展开</button>
      `;
      bar.classList.remove('hidden');

      bar.querySelector('#btnRestoreReturnContext').onclick = () => {
        const expId = rc.expandedBillId;
        const scrollPos = rc.scrollPosition || 0;
        this.state.returnContext = null;
        PageEntry.setExpandedRecentBillId(expId);
        this.navigateTo('ENTRY');
        const entryFormScroll = document.getElementById('entryFormScroll');
        if (entryFormScroll) entryFormScroll.scrollTop = scrollPos;
      };
    },

    /* ==========================================================================
       元数据变更通知与停用引用检查
       ========================================================================== */

    onMetadataMutated() {
      Components.refreshAllSelectors();
      this.updateDisabledRefBanner();
      if (this.state.route === 'ENTRY') {
        PageEntry.renderContextRail();
      } else if (this.state.route === 'BILLS') {
        PageBills.renderBillsPage(true);
      }
    },

    reconcileEntryAfterMetadataModal() {
      const f = this.state.entryForm;
      const catMap = new Map(this.state.data.categories.map((c) => [c.id, c]));
      const tagMap = new Map(this.state.data.tags.map((t) => [t.id, t]));

      const notices = [];
      if (f.categoryId) {
        const c = catMap.get(f.categoryId);
        if (!c || !c.enabled || !Domain.isCategoryCompatible(c, f.type)) {
          f.categoryId = null;
          notices.push('原选分类已被停用、删除或不再兼容，请重新选择分类');
        }
      }
      if (f.tagIds && f.tagIds.length > 0) {
        const validTags = f.tagIds.filter((tid) => {
          const t = tagMap.get(tid);
          return t && t.enabled;
        });
        if (validTags.length !== f.tagIds.length) {
          f.tagIds = validTags;
          notices.push('部分已选标签已被停用或删除，已从当前表单移除');
        }
      }

      if (notices.length > 0) {
        this.showToast(notices.join('；'));
      }
      if (this.state.route === 'ENTRY') {
        PageEntry.renderEntryPage();
      }
    },

    updateDisabledRefBanner() {
      const banner = document.getElementById('disabledRefBanner');
      if (!banner || this.state.dismissedDisabledRefBanner) {
        banner?.classList.add('hidden');
        return;
      }
      const disabledCatIds = new Set(this.state.data.categories.filter((c) => !c.enabled).map((c) => c.id));
      const disabledTagIds = new Set(this.state.data.tags.filter((t) => !t.enabled).map((t) => t.id));

      const affectedBills = this.state.data.bills.filter(
        (b) => disabledCatIds.has(b.categoryId) || (b.tagIds || []).some((tid) => disabledTagIds.has(tid))
      );

      if (affectedBills.length === 0) {
        banner.classList.add('hidden');
        return;
      }

      banner.innerHTML = `
        <span>存在 <strong>${affectedBills.length}</strong> 笔历史账单引用了已停用的分类或标签（历史数据保留，新账单不可再选）。</span>
        <div style="display:flex;align-items:center;gap:8px;">
          <button type="button" class="link-btn" id="btnInspectDisabledMeta">管理停用项</button>
          <button type="button" class="icon-btn" id="btnCloseDisabledBanner" style="width:24px;height:24px;" aria-label="本次运行期关闭提醒">${icon('close')}</button>
        </div>
      `;
      banner.classList.remove('hidden');

      banner.querySelector('#btnInspectDisabledMeta').onclick = (e) => {
        Components.openMetadataManagerModal('categories', null, e.currentTarget);
      };
      banner.querySelector('#btnCloseDisabledBanner').onclick = () => {
        this.state.dismissedDisabledRefBanner = true;
        banner.classList.add('hidden');
      };
    },

    /* ==========================================================================
       演示状态切换器（支持 8 种状态实时切换与 URL ?demoState= 同步）
       ========================================================================== */

    bindDemoStateSwitcher() {
      const wrap = document.getElementById('demoSwitcherWrap');
      const btn = document.getElementById('demoStateBtn');
      const menu = document.getElementById('demoStateMenu');

      const renderMenu = () => {
        menu.innerHTML = DEMO_STATES.map((st) => `
          <button
            type="button"
            role="option"
            aria-selected="${this.state.demoState === st.id}"
            class="demo-state-option ${this.state.demoState === st.id ? 'active' : ''}"
            data-demo-opt="${st.id}"
          >
            <span class="demo-opt-title">
              <span>${Domain.escapeHtml(st.label)}</span>
              ${this.state.demoState === st.id ? '<span>✓</span>' : ''}
            </span>
            <span class="demo-opt-desc">${Domain.escapeHtml(st.desc)}</span>
          </button>
        `).join('');

        menu.querySelectorAll('[data-demo-opt]').forEach((optBtn) => {
          optBtn.onclick = () => {
            menu.classList.add('hidden');
            btn.setAttribute('aria-expanded', 'false');
            this.applyDemoState(optBtn.dataset.demoOpt, true);
          };
        });
      };

      btn.onclick = () => {
        const isHidden = menu.classList.contains('hidden');
        if (isHidden) {
          renderMenu();
          menu.classList.remove('hidden');
          btn.setAttribute('aria-expanded', 'true');
        } else {
          menu.classList.add('hidden');
          btn.setAttribute('aria-expanded', 'false');
        }
      };

      document.addEventListener('mousedown', (e) => {
        if (!wrap.contains(e.target) && !menu.classList.contains('hidden')) {
          menu.classList.add('hidden');
          btn.setAttribute('aria-expanded', 'false');
        }
      });
    },

    applyDemoState(nextStateId, updateUrl = true) {
      const prevState = this.state.demoState;
      this.state.demoState = nextStateId;

      // 若此前从 empty 状态清空过演示账单，切离 empty 时自动恢复虚构演示账单
      if (prevState === 'empty' && nextStateId !== 'empty' && this.state.backupBillsForEmptyDemo) {
        this.state.data.bills = this.state.backupBillsForEmptyDemo;
        this.state.backupBillsForEmptyDemo = null;
      }

      // 若此前从 filter_empty 设置了特殊无结果关键词，切回 normal 时自动清理
      if (prevState === 'filter_empty' && nextStateId === 'normal') {
        this.state.billsView.query.keyword = '';
      }

      const meta = DEMO_STATES.find((s) => s.id === nextStateId) || DEMO_STATES[0];
      document.getElementById('appWindow').dataset.demoState = meta.id;
      document.getElementById('demoStateText').textContent = meta.label;

      const dot = document.getElementById('demoStateDot');
      dot.className = `demo-dot ${meta.tone === 'err' ? 'err' : meta.tone === 'warn' ? 'warn' : ''}`;

      if (updateUrl) {
        try {
          const url = new URL(window.location.href);
          if (nextStateId === 'normal') url.searchParams.delete('demoState');
          else url.searchParams.set('demoState', nextStateId);
          window.history.replaceState({}, '', url.toString());
        } catch (_) {}
      }

      PageEntry.closeEntryAiPanel?.();

      if (nextStateId === 'empty') {
        if (!this.state.backupBillsForEmptyDemo) {
          this.state.backupBillsForEmptyDemo = JSON.parse(JSON.stringify(this.state.data.bills));
        }
        this.state.data.bills = [];
        this.state.billsView.query = { types: [], categoryIds: [], tagIds: [], keyword: '', importBatchId: null };
        this.state.billsView.outerRange = null;
        this.state.billsView.granularityOverride = null;
        this.state.billsView.selection = { kind: 'NONE' };
        this.navigateTo('BILLS');
        this.showToast('已切换至“空数据”状态：可验证周期无账单空态与记一笔联动');
        return;
      }

      if (nextStateId === 'filter_empty') {
        this.state.billsView.query.keyword = '星际船票_无匹配筛选演示';
        this.navigateTo('BILLS');
        this.showToast('已切换至“筛选无结果”状态：可验证清除筛选恢复');
        return;
      }

      if (nextStateId === 'save_failed') {
        if (this.state.route === 'ENTRY') {
          this.state.entryStatus = { kind: 'save-failed' };
          this.state.entryErrors = {
            banner: '当前处于“保存失败”演示态：点击“保存账单”或“存为草稿”将模拟写入失败并完整保留用户输入。'
          };
        }
        this.renderCurrentRoute();
        this.showToast('已开启“保存失败”模拟：所有保存操作将保留输入并展示错误恢复');
        return;
      }

      if (nextStateId === 'ai_unavailable') {
        this.renderCurrentRoute();
        this.showToast('已切换至“AI 不可用”状态：记一笔自然语言输入与导入 AI 已自动降级');
        return;
      }

      if (nextStateId === 'import_conflict') {
        PageImport.loadConflictShowcaseIntoImport();
        this.navigateTo('IMPORT');
        this.showToast('已直达导入第 3 阶段并预载 AI 分类冲突与疑似重复演示');
        return;
      }

      if (nextStateId === 'import_failed') {
        if (this.state.importState.step < 3) {
          PageImport.loadConflictShowcaseIntoImport();
          // 将待处理自动设为默认分类以便直接测试点击提交触发原子失败
          const settings = this.state.data.settings;
          for (const r of this.state.importState.previewRows) {
            if (!r.isInvalid && !r.selectedCategoryId) {
              r.selectedCategoryId = r.type === 'INCOME' ? settings.defaultIncomeCategoryId : settings.defaultExpenseCategoryId;
              r.decisionState = 'RESOLVED';
              r.userConfirmedCategory = true;
            }
          }
        }
        this.navigateTo('IMPORT');
        this.showToast('已开启“导入失败”模拟：点击提交将验证零部分写入与预览保留');
        return;
      }

      // normal 或 loading
      this.state.entryErrors = {};
      if (this.state.entryStatus.kind === 'save-failed') {
        this.state.entryStatus = { kind: 'unsaved' };
      }
      if (this.state.importState) {
        this.state.importState.commitError = '';
      }
      this.renderCurrentRoute();
      this.updateDisabledRefBanner();
    },

    bindGlobalKeyboard() {
      document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape') {
          // 按优先级逐层收起：二级对话框 -> 弹出浮层 -> 模态框 -> 侧栏 AI 展开面板 -> 记一笔标题区 AI 面板 -> 演示状态菜单 -> 最近账单原位展开
          if (Components.handleTopLayerEscape()) {
            e.preventDefault();
            return;
          }
          if (this.isSidebarAiFlyoutOpen?.()) {
            e.preventDefault();
            this.closeSidebarAiFlyout(false);
            document.getElementById('navAiPlaceholder')?.focus();
            return;
          }
          if (PageEntry.isEntryAiPanelOpen?.()) {
            e.preventDefault();
            PageEntry.closeEntryAiPanel(true);
            return;
          }
          const demoMenu = document.getElementById('demoStateMenu');
          if (demoMenu && !demoMenu.classList.contains('hidden')) {
            e.preventDefault();
            demoMenu.classList.add('hidden');
            document.getElementById('demoStateBtn')?.focus();
            return;
          }
          if (PageEntry.getExpandedRecentBillId()) {
            e.preventDefault();
            PageEntry.closeRecentInplaceOverlay(true);
          }
        }
      });
    },

    /**
     * 页面顶部轻提示（渐显滑入，默认 3 秒消失，鼠标移入暂停倒计时，鼠标移出重新计时）
     */
    showToast(message, durationMs = 3000) {
      const container = document.getElementById('toastContainer');
      if (!container) return;
      const item = document.createElement('div');
      item.className = 'toast-item';
      item.setAttribute('role', 'status');
      item.textContent = message;
      container.appendChild(item);

      let timerId = null;
      const dismiss = () => {
        if (timerId) {
          clearTimeout(timerId);
          timerId = null;
        }
        item.classList.add('closing');
        setTimeout(() => {
          item.remove();
        }, 160);
      };

      const startTimer = () => {
        if (timerId) clearTimeout(timerId);
        timerId = setTimeout(dismiss, durationMs);
      };

      item.addEventListener('mouseenter', () => {
        if (timerId) {
          clearTimeout(timerId);
          timerId = null;
        }
      });

      item.addEventListener('mouseleave', () => {
        startTimer();
      });

      startTimer();
    }
  };

  window.StarFlow.App = App;

  document.addEventListener('DOMContentLoaded', () => {
    App.init();
  });
})();
