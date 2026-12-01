/* ==========================================================================
   星记 StarFlow — 统一可复用交互组件与弹层模块
   包含：模态栈、分类选择器、标签输入器（含拼音组合保护）、单日期日历、时间轮盘、
         一体化双日历日期范围、分类/标签创建与管理弹层（含引用统计与删除影响摘要）
   ========================================================================== */
(function () {
  window.StarFlow = window.StarFlow || {};
  const { icon, CATEGORY_ICON_KEYS, PALETTE_COLORS } = window.StarFlow.Icons;
  const { DEMO_TODAY, DEMO_NOW_TIME } = window.StarFlow.MockData;
  const Domain = window.StarFlow.Domain;

  /* ==========================================================================
     1. 弹层与浮层基础设施（支持焦点恢复、二级嵌套弹层与 Esc 逐层关闭）
     ========================================================================== */

  let activePopoverCleanup = null;
  let activeModalCloseHandler = null;
  let modalReturnFocusEl = null;
  const stackedDialogs = [];

  function closePopover(restoreFocus = false) {
    const root = document.getElementById('popoverRoot');
    if (activePopoverCleanup) {
      const fn = activePopoverCleanup;
      activePopoverCleanup = null;
      fn(restoreFocus);
    }
    if (root) root.innerHTML = '';
  }

  function positionFloatingElement(el, anchorRect, preferredWidth, preferredHeight) {
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    let left = anchorRect.left;
    let top = anchorRect.bottom + 6;

    if (left + preferredWidth > vw - 16) {
      left = Math.max(16, vw - preferredWidth - 16);
    }
    if (top + preferredHeight > vh - 16 && anchorRect.top > preferredHeight + 20) {
      top = anchorRect.top - preferredHeight - 6;
    } else if (top + preferredHeight > vh - 12) {
      top = Math.max(12, vh - preferredHeight - 12);
    }

    el.style.left = `${Math.round(left)}px`;
    el.style.top = `${Math.round(top)}px`;
  }

  function openModal({ html, sizeClass = '', onMount, onRequestClose, triggerEl }) {
    closePopover(false);
    const modalRoot = document.getElementById('modalRoot');
    modalReturnFocusEl = triggerEl || document.activeElement;
    modalRoot.innerHTML = `
      <div class="modal-dialog ${sizeClass}" role="dialog" aria-modal="true">
        ${html}
      </div>
    `;
    modalRoot.classList.remove('hidden');

    const dialog = modalRoot.querySelector('.modal-dialog');
    activeModalCloseHandler = onRequestClose || (() => closeModal(true));

    modalRoot.onclick = (e) => {
      if (e.target === modalRoot && stackedDialogs.length === 0) {
        activeModalCloseHandler();
      }
    };

    if (onMount) onMount(dialog);

    requestAnimationFrame(() => {
      const firstFocusable = dialog.querySelector('input:not([disabled]), button:not([disabled]), select:not([disabled]), textarea:not([disabled])');
      if (firstFocusable) firstFocusable.focus();
    });
  }

  function closeModal(restoreFocus = true) {
    const modalRoot = document.getElementById('modalRoot');
    modalRoot.classList.add('hidden');
    modalRoot.innerHTML = '';
    activeModalCloseHandler = null;
    if (restoreFocus && modalReturnFocusEl && typeof modalReturnFocusEl.focus === 'function') {
      modalReturnFocusEl.focus();
    }
    modalReturnFocusEl = null;
  }

  /**
   * 二级叠层对话框（用于在编辑弹层或管理弹层之上打开“新建分类/标签”或“放弃修改确认”而不破坏底层输入）
   */
  function openStackedDialog({ html, sizeClass = 'modal-sm', onMount, onCancel, triggerEl }) {
    const prevFocus = triggerEl || document.activeElement;
    const backdrop = document.createElement('div');
    backdrop.className = 'submodal-backdrop';
    backdrop.innerHTML = `
      <div class="modal-dialog ${sizeClass}" role="dialog" aria-modal="true">
        ${html}
      </div>
    `;
    document.body.appendChild(backdrop);

    const record = {
      backdrop,
      prevFocus,
      close(restore = true) {
        const idx = stackedDialogs.indexOf(record);
        if (idx >= 0) stackedDialogs.splice(idx, 1);
        backdrop.remove();
        if (restore && prevFocus && typeof prevFocus.focus === 'function') {
          prevFocus.focus();
        }
      },
      cancel() {
        if (onCancel) onCancel();
        record.close(true);
      }
    };
    stackedDialogs.push(record);

    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) record.cancel();
    });

    const dialog = backdrop.querySelector('.modal-dialog');
    if (onMount) onMount(dialog, record);

    requestAnimationFrame(() => {
      const first = dialog.querySelector('input:not([disabled]), button:not([disabled]), select:not([disabled])');
      if (first) first.focus();
    });

    return record;
  }

  function handleTopLayerEscape() {
    if (stackedDialogs.length > 0) {
      stackedDialogs[stackedDialogs.length - 1].cancel();
      return true;
    }
    if (activePopoverCleanup) {
      closePopover(true);
      return true;
    }
    if (activeModalCloseHandler) {
      activeModalCloseHandler();
      return true;
    }
    return false;
  }

  /* ==========================================================================
     2. 统一分类创建/编辑浮层 & 标签创建/编辑浮层（全局唯一实现）
     ========================================================================== */

  function openCategoryFormDialog({ mode = 'create', initialName = '', defaultScope = 'EXPENSE', editingCategory = null, onSaved, onCancel, triggerEl }) {
    const app = window.StarFlow.App;
    const isEdit = mode === 'edit' && editingCategory;
    let curScope = isEdit ? editingCategory.scope : (defaultScope || 'EXPENSE');
    let curIcon = isEdit ? (editingCategory.iconKey || 'utensils') : (curScope === 'INCOME' ? 'allowance' : 'utensils');
    let curColor = isEdit ? editingCategory.colorHex : (curScope === 'INCOME' ? '#248A5B' : '#0071E3');

    const title = isEdit ? `编辑分类 · ${Domain.escapeHtml(editingCategory.name)}` : '新建分类';

    const html = `
      <div class="modal-header">
        <h3 class="modal-title">${title}</h3>
        <button type="button" class="icon-btn" data-action="cancel" aria-label="关闭">${icon('close')}</button>
      </div>
      <div class="modal-body" style="display:flex;flex-direction:column;gap:14px;">
        <div>
          <label class="field-label" for="catModalNameInput">分类名称</label>
          <input id="catModalNameInput" type="text" class="text-input" maxlength="30" value="${Domain.escapeHtml(isEdit ? editingCategory.name : initialName)}" placeholder="输入 1～30 字分类名称" style="margin-top:6px;" />
          <div id="catModalError" class="field-error-msg hidden"></div>
          <div id="catDisabledConflictBox" class="field-warn-msg hidden" style="margin-top:8px;"></div>
        </div>

        <div>
          <span class="field-label">适用收支范围</span>
          <div class="segmented-control" id="catModalScopeSeg" style="margin-top:6px;display:flex;width:fit-content;">
            <button type="button" class="seg-btn ${curScope === 'EXPENSE' ? 'active' : ''}" data-scope="EXPENSE">仅支出</button>
            <button type="button" class="seg-btn ${curScope === 'INCOME' ? 'active' : ''}" data-scope="INCOME">仅收入</button>
            <button type="button" class="seg-btn ${curScope === 'BOTH' ? 'active' : ''}" data-scope="BOTH">收支通用</button>
          </div>
        </div>

        <div>
          <span class="field-label">选择图标</span>
          <div class="swatch-grid" id="catModalIcons" style="margin-top:6px;">
            ${CATEGORY_ICON_KEYS.map((it) => `
              <button type="button" class="icon-choice-btn ${it.key === curIcon ? 'selected' : ''}" data-icon-key="${it.key}" title="${it.label}" aria-label="${it.label}图标">
                ${icon(it.key)}
              </button>
            `).join('')}
          </div>
        </div>

        <div>
          <span class="field-label">标识颜色</span>
          <div class="swatch-grid" id="catModalColors" style="margin-top:6px;">
            ${PALETTE_COLORS.map((hex) => `
              <button type="button" class="color-swatch ${hex.toLowerCase() === curColor.toLowerCase() ? 'selected' : ''}" data-color="${hex}" style="background:${hex};" aria-label="颜色 ${hex}"></button>
            `).join('')}
          </div>
        </div>
      </div>
      <div class="modal-footer">
        <button type="button" class="btn" data-action="cancel">取消</button>
        <button type="button" class="btn btn-primary" data-action="save">${isEdit ? '保存分类' : '创建并选中'}</button>
      </div>
    `;

    openStackedDialog({
      html,
      sizeClass: 'modal-sm',
      triggerEl,
      onCancel,
      onMount(dialog, record) {
        const nameInput = dialog.querySelector('#catModalNameInput');
        const errBox = dialog.querySelector('#catModalError');
        const disabledBox = dialog.querySelector('#catDisabledConflictBox');

        dialog.querySelectorAll('[data-action="cancel"]').forEach((btn) => {
          btn.onclick = () => record.cancel();
        });

        dialog.querySelectorAll('#catModalScopeSeg .seg-btn').forEach((btn) => {
          btn.onclick = () => {
            if (isEdit && editingCategory.isSystemDefault && btn.dataset.scope !== 'BOTH') {
              errBox.textContent = '系统默认分类必须保持“收支通用”范围';
              errBox.classList.remove('hidden');
              return;
            }
            curScope = btn.dataset.scope;
            dialog.querySelectorAll('#catModalScopeSeg .seg-btn').forEach((b) => b.classList.toggle('active', b === btn));
          };
        });

        dialog.querySelectorAll('#catModalIcons .icon-choice-btn').forEach((btn) => {
          btn.onclick = () => {
            curIcon = btn.dataset.iconKey;
            dialog.querySelectorAll('#catModalIcons .icon-choice-btn').forEach((b) => b.classList.toggle('selected', b === btn));
          };
        });

        dialog.querySelectorAll('#catModalColors .color-swatch').forEach((btn) => {
          btn.onclick = () => {
            curColor = btn.dataset.color;
            dialog.querySelectorAll('#catModalColors .color-swatch').forEach((b) => b.classList.toggle('selected', b === btn));
          };
        });

        const submit = () => {
          errBox.classList.add('hidden');
          disabledBox.classList.add('hidden');

          if (app.state.demoState === 'save_failed') {
            errBox.textContent = '保存失败：演示写入异常，已保留您填写的名称与配置，请重试。';
            errBox.classList.remove('hidden');
            return;
          }

          const trimmed = nameInput.value.trim();
          if (!trimmed) {
            errBox.textContent = '请输入分类名称';
            errBox.classList.remove('hidden');
            return;
          }
          const norm = Domain.normalizeMetaName(trimmed);
          const conflict = app.state.data.categories.find(
            (c) => (!isEdit || c.id !== editingCategory.id) && Domain.normalizeMetaName(c.name) === norm
          );

          if (conflict) {
            if (!conflict.enabled) {
              disabledBox.innerHTML = `
                <div>已存在同名停用分类“<strong>${Domain.escapeHtml(conflict.name)}</strong>”，不允许重复创建同名项。</div>
                <div style="margin-top:6px;">
                  <button type="button" class="btn btn-sm btn-soft" id="btnManageDisabledCat">前往管理该停用分类</button>
                </div>
              `;
              disabledBox.classList.remove('hidden');
              dialog.querySelector('#btnManageDisabledCat').onclick = () => {
                record.close(false);
                openMetadataManagerModal('categories', conflict.id);
              };
              return;
            }
            errBox.textContent = `分类“${conflict.name}”已存在（忽略首尾空白与字母大小写）`;
            errBox.classList.remove('hidden');
            return;
          }

          // 编辑范围收窄兼容性校验
          if (isEdit && curScope !== 'BOTH') {
            const incompatibleBills = app.state.data.bills.filter(
              (b) => b.categoryId === editingCategory.id && b.type !== curScope
            );
            if (incompatibleBills.length > 0) {
              errBox.textContent = `无法改为该范围：已有 ${incompatibleBills.length} 笔历史账单方向不一致`;
              errBox.classList.remove('hidden');
              return;
            }
          }

          if (isEdit) {
            editingCategory.name = trimmed;
            editingCategory.scope = curScope;
            editingCategory.iconKey = curIcon;
            editingCategory.colorHex = curColor;
            app.onMetadataMutated();
            record.close(true);
            if (onSaved) onSaved(editingCategory);
            app.showToast(`已更新分类“${trimmed}”`);
          } else {
            const created = {
              id: `cat-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
              name: trimmed,
              scope: curScope,
              iconKey: curIcon,
              colorHex: curColor,
              enabled: true,
              builtIn: false
            };
            app.state.data.categories.push(created);
            app.onMetadataMutated();
            record.close(false);
            if (onSaved) onSaved(created);
            app.showToast(`已创建并选中分类“${trimmed}”`);
          }
        };

        dialog.querySelector('[data-action="save"]').onclick = submit;
        nameInput.addEventListener('keydown', (e) => {
          if (e.key === 'Enter' && !e.isComposing) {
            e.preventDefault();
            submit();
          }
        });
      }
    });
  }

  function openTagFormDialog({ mode = 'create', initialName = '', editingTag = null, onSaved, onCancel, triggerEl }) {
    const app = window.StarFlow.App;
    const isEdit = mode === 'edit' && editingTag;
    let curColor = isEdit ? editingTag.colorHex : PALETTE_COLORS[(app.state.data.tags.length) % PALETTE_COLORS.length];

    const html = `
      <div class="modal-header">
        <h3 class="modal-title">${isEdit ? `编辑标签 · ${Domain.escapeHtml(editingTag.name)}` : '新建标签'}</h3>
        <button type="button" class="icon-btn" data-action="cancel" aria-label="关闭">${icon('close')}</button>
      </div>
      <div class="modal-body" style="display:flex;flex-direction:column;gap:14px;">
        <div>
          <label class="field-label" for="tagModalNameInput">标签名称</label>
          <input id="tagModalNameInput" type="text" class="text-input" maxlength="30" value="${Domain.escapeHtml(isEdit ? editingTag.name : initialName)}" placeholder="输入 1～30 字标签名称" style="margin-top:6px;" />
          <div id="tagModalError" class="field-error-msg hidden"></div>
          <div id="tagDisabledConflictBox" class="field-warn-msg hidden" style="margin-top:8px;"></div>
        </div>
        <div>
          <span class="field-label">标签颜色</span>
          <div class="swatch-grid" id="tagModalColors" style="margin-top:6px;">
            ${PALETTE_COLORS.map((hex) => `
              <button type="button" class="color-swatch ${hex.toLowerCase() === curColor.toLowerCase() ? 'selected' : ''}" data-color="${hex}" style="background:${hex};" aria-label="颜色 ${hex}"></button>
            `).join('')}
          </div>
        </div>
      </div>
      <div class="modal-footer">
        <button type="button" class="btn" data-action="cancel">取消</button>
        <button type="button" class="btn btn-primary" data-action="save">${isEdit ? '保存标签' : '创建并加入已选'}</button>
      </div>
    `;

    openStackedDialog({
      html,
      sizeClass: 'modal-sm',
      triggerEl,
      onCancel,
      onMount(dialog, record) {
        const nameInput = dialog.querySelector('#tagModalNameInput');
        const errBox = dialog.querySelector('#tagModalError');
        const disabledBox = dialog.querySelector('#tagDisabledConflictBox');

        dialog.querySelectorAll('[data-action="cancel"]').forEach((b) => {
          b.onclick = () => record.cancel();
        });

        dialog.querySelectorAll('#tagModalColors .color-swatch').forEach((btn) => {
          btn.onclick = () => {
            curColor = btn.dataset.color;
            dialog.querySelectorAll('#tagModalColors .color-swatch').forEach((b) => b.classList.toggle('selected', b === btn));
          };
        });

        const submit = () => {
          errBox.classList.add('hidden');
          disabledBox.classList.add('hidden');

          if (app.state.demoState === 'save_failed') {
            errBox.textContent = '保存失败：演示写入异常，已保留当前输入，请重试。';
            errBox.classList.remove('hidden');
            return;
          }

          const trimmed = nameInput.value.trim();
          if (!trimmed) {
            errBox.textContent = '请输入标签名称';
            errBox.classList.remove('hidden');
            return;
          }

          const norm = Domain.normalizeMetaName(trimmed);
          const conflict = app.state.data.tags.find(
            (t) => (!isEdit || t.id !== editingTag.id) && Domain.normalizeMetaName(t.name) === norm
          );

          if (conflict) {
            if (!conflict.enabled) {
              disabledBox.innerHTML = `
                <div>已存在同名停用标签“<strong>${Domain.escapeHtml(conflict.name)}</strong>”，不允许重复创建同名项。</div>
                <div style="margin-top:6px;">
                  <button type="button" class="btn btn-sm btn-soft" id="btnManageDisabledTag">前往管理该停用标签</button>
                </div>
              `;
              disabledBox.classList.remove('hidden');
              dialog.querySelector('#btnManageDisabledTag').onclick = () => {
                record.close(false);
                openMetadataManagerModal('tags', conflict.id);
              };
              return;
            }
            errBox.textContent = `标签“${conflict.name}”已存在`;
            errBox.classList.remove('hidden');
            return;
          }

          if (isEdit) {
            editingTag.name = trimmed;
            editingTag.colorHex = curColor;
            app.onMetadataMutated();
            record.close(true);
            if (onSaved) onSaved(editingTag);
            app.showToast(`已更新标签“${trimmed}”`);
          } else {
            const created = {
              id: `tag-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
              name: trimmed,
              colorHex: curColor,
              enabled: true
            };
            app.state.data.tags.push(created);
            app.onMetadataMutated();
            record.close(false);
            if (onSaved) onSaved(created);
            app.showToast(`已创建标签“${trimmed}”`);
          }
        };

        dialog.querySelector('[data-action="save"]').onclick = submit;
        nameInput.addEventListener('keydown', (e) => {
          if (e.key === 'Enter' && !e.isComposing) {
            e.preventDefault();
            submit();
          }
        });
      }
    });
  }

  /* ==========================================================================
     3. 统一分类选择器组件（复用标签输入器交互骨架：输入框 + 右侧箭头下拉、搜索高亮、键盘选择、IME 保护、创建与自动选中）
     ========================================================================== */

  const liveCategorySelectors = new Set();

  function mountCategorySelector(container, options) {
    const app = window.StarFlow.App;
    const {
      getBillType = () => 'EXPENSE',
      multiple = false,
      allowCreate = true,
      initialSelectedIds = [],
      retainedDisabledId = null, // 编辑历史账单时允许保留原停用分类展示
      onChange
    } = options;

    let selectedIds = [...initialSelectedIds];
    let searchText = '';
    let isComposing = false;
    let imeFallbackTimer = null;
    let dropdownExpanded = false;
    let kbdIndex = 0;

    container.classList.add('cat-selector-root');

    function getCompatibleList() {
      return Domain.getCompatibleCategoriesForSelector(
        app.state.data.categories,
        app.state.data.bills,
        getBillType()
      );
    }

    function render(focusText = false, caretPos = null) {
      const compatible = getCompatibleList();
      const allMap = new Map(app.state.data.categories.map((c) => [c.id, c]));
      const activeSingleCat = !multiple && selectedIds[0] ? allMap.get(selectedIds[0]) : null;

      container.innerHTML = `
        <div class="tag-input-box cat-select-box">
          ${!multiple && activeSingleCat ? `
            <span class="cat-inline-selected ${activeSingleCat.enabled ? '' : 'disabled-cat'}">
              <span class="tag-pill-dot" style="background:${activeSingleCat.colorHex};"></span>
              <span>${Domain.escapeHtml(activeSingleCat.name)}${activeSingleCat.enabled ? '' : ' (已停用)'}</span>
            </span>
          ` : ''}
          ${multiple ? selectedIds.map((cid) => {
            const cat = allMap.get(cid);
            if (!cat) return '';
            return `
              <span class="tag-pill" aria-label="已选分类 ${Domain.escapeHtml(cat.name)}">
                <span class="tag-pill-dot" style="background:${cat.colorHex};"></span>
                <span>${Domain.escapeHtml(cat.name)}${cat.enabled ? '' : ' (已停用)'}</span>
                <button type="button" class="tag-pill-remove" data-remove-cat="${cid}" aria-label="移除分类 ${Domain.escapeHtml(cat.name)}">×</button>
              </span>
            `;
          }).join('') : ''}
          <input
            type="text"
            class="tag-text-field cat-search-input"
            placeholder="${multiple
              ? '输入搜索已有分类或点击右侧展开…'
              : activeSingleCat
                ? (allowCreate ? '搜索切换或新建分类…' : '搜索切换分类…')
                : (allowCreate ? '请选择分类，输入可搜索或新建…' : '请选择或搜索分类…')}"
            value="${Domain.escapeHtml(searchText)}"
            aria-label="搜索或选择分类"
          />
          <button
            type="button"
            class="tag-dropdown-toggle"
            aria-label="${dropdownExpanded ? '收起分类候选' : '展开分类候选'}"
            title="${dropdownExpanded ? '收起分类候选' : '展开分类候选'}"
          >
            ${icon('chevronDown')}
          </button>
        </div>
        <div class="selector-dropdown ${dropdownExpanded ? '' : 'hidden'}" role="listbox" aria-label="分类候选列表"></div>
      `;

      const box = container.querySelector('.cat-select-box');
      const input = container.querySelector('.cat-search-input');
      const toggleBtn = container.querySelector('.tag-dropdown-toggle');
      const dropdown = container.querySelector('.selector-dropdown');

      box.addEventListener('click', (e) => {
        if (e.target.closest('[data-remove-cat]') || e.target.closest('.tag-dropdown-toggle')) return;
        if (!dropdownExpanded) {
          dropdownExpanded = true;
          kbdIndex = 0;
          render(true, input.selectionStart);
          return;
        }
        input.focus();
      });

      container.querySelectorAll('[data-remove-cat]').forEach((btn) => {
        btn.onclick = (e) => {
          e.stopPropagation();
          selectedIds = selectedIds.filter((id) => id !== btn.dataset.removeCat);
          render(true, 0);
          if (onChange) onChange([...selectedIds]);
        };
      });

      toggleBtn.onclick = (e) => {
        e.stopPropagation();
        dropdownExpanded = !dropdownExpanded;
        kbdIndex = 0;
        render(dropdownExpanded, input.value.length);
      };

      if (dropdownExpanded) {
        populateDropdown(dropdown, compatible, input);
      }

      bindCatInputEvents(input, dropdown, compatible);

      if (focusText) {
        input.focus();
        const pos = caretPos != null ? caretPos : input.value.length;
        input.setSelectionRange(pos, pos);
      }
    }

    function populateDropdown(dropdown, compatible, inputEl) {
      const q = searchText.trim();
      const normQ = Domain.normalizeMetaName(q);
      const matched = q
        ? compatible.filter((c) => Domain.normalizeMetaName(c.name).includes(normQ))
        : compatible;

      const exactEnabledCompatible = q
        ? app.state.data.categories.find(
            (c) => c.enabled && Domain.normalizeMetaName(c.name) === normQ && Domain.isCategoryCompatible(c, getBillType())
          )
        : null;

      const items = matched.map((cat) => ({ kind: 'cat', cat }));

      if (allowCreate && q && !exactEnabledCompatible) {
        items.push({ kind: 'create', rawName: q });
      }

      if (kbdIndex >= items.length) kbdIndex = Math.max(0, items.length - 1);

      if (items.length === 0) {
        dropdown.innerHTML = `<div style="padding:10px 12px;font-size:12.5px;color:var(--text-tertiary);">未找到匹配的分类</div>`;
        return;
      }

      dropdown.innerHTML = items.map((item, idx) => {
        if (item.kind === 'cat') {
          const isSel = selectedIds.includes(item.cat.id);
          return `
            <button
              type="button"
              role="option"
              aria-selected="${isSel}"
              class="dropdown-item ${isSel ? 'is-selected' : ''} ${idx === kbdIndex ? 'kbd-active' : ''}"
              data-idx="${idx}"
              data-cat-id="${item.cat.id}"
            >
              <span style="display:inline-flex;align-items:center;gap:8px;min-width:0;">
                <span class="tag-pill-dot" style="background:${item.cat.colorHex};"></span>
                <span>${Domain.highlightMatch(item.cat.name, q)}</span>
              </span>
              <span class="dropdown-right-meta">
                <span class="num">${item.cat.usageCount} 笔</span>
                <span class="dropdown-select-action">${isSel ? '已选' : '选择'}</span>
              </span>
            </button>
          `;
        }
        return `
          <button
            type="button"
            class="dropdown-item create-action ${idx === kbdIndex ? 'kbd-active' : ''}"
            data-idx="${idx}"
            data-create-cat="1"
          >
            <span>＋ 创建“${Domain.escapeHtml(item.rawName)}”分类</span>
            <span style="font-size:11.5px;font-weight:400;color:var(--text-secondary);">Enter</span>
          </button>
        `;
      }).join('');

      dropdown.querySelectorAll('[data-cat-id]').forEach((btn) => {
        btn.onclick = () => selectCategory(btn.dataset.catId);
      });

      const createBtn = dropdown.querySelector('[data-create-cat]');
      if (createBtn) {
        createBtn.onclick = () => triggerCreateFlow(q, inputEl);
      }
    }

    function triggerCreateFlow(rawName, triggerEl) {
      const norm = Domain.normalizeMetaName(rawName);
      openCategoryFormDialog({
        mode: 'create',
        initialName: rawName.trim(),
        defaultScope: getBillType() === 'INCOME' ? 'INCOME' : 'EXPENSE',
        triggerEl,
        onSaved(newCat) {
          searchText = '';
          dropdownExpanded = false;
          if (multiple) {
            if (!selectedIds.includes(newCat.id)) selectedIds.push(newCat.id);
          } else {
            selectedIds = [newCat.id];
          }
          render(false);
          if (onChange) onChange(multiple ? [...selectedIds] : selectedIds[0]);
        },
        onCancel() {
          render(true);
        }
      });

      const disabledConflict = app.state.data.categories.find(
        (c) => !c.enabled && Domain.normalizeMetaName(c.name) === norm
      );
      if (disabledConflict) {
        requestAnimationFrame(() => {
          const topDialog = stackedDialogs[stackedDialogs.length - 1];
          topDialog?.backdrop?.querySelector('[data-action="save"]')?.click();
        });
      }
    }

    function selectCategory(catId) {
      if (multiple) {
        if (selectedIds.includes(catId)) {
          selectedIds = selectedIds.filter((id) => id !== catId);
        } else {
          selectedIds.push(catId);
        }
        searchText = '';
        render(true, 0);
        if (onChange) onChange([...selectedIds]);
      } else {
        selectedIds = [catId];
        searchText = '';
        dropdownExpanded = false;
        render(false);
        if (onChange) onChange(catId);
      }
    }

    function bindCatInputEvents(input, dropdown, compatible) {
      input.addEventListener('focus', () => {
        if (!dropdownExpanded) {
          dropdownExpanded = true;
          kbdIndex = 0;
          dropdown.classList.remove('hidden');
          populateDropdown(dropdown, compatible, input);
        }
      });

      // 与标签输入器共享完整 IME 组合事件保护 + 250ms 停顿回退
      input.addEventListener('compositionstart', () => {
        isComposing = true;
        if (imeFallbackTimer) {
          clearTimeout(imeFallbackTimer);
          imeFallbackTimer = null;
        }
      });

      input.addEventListener('compositionend', () => {
        isComposing = false;
        if (imeFallbackTimer) {
          clearTimeout(imeFallbackTimer);
          imeFallbackTimer = null;
        }
        searchText = input.value;
        dropdownExpanded = true;
        kbdIndex = 0;
        render(true, input.selectionStart);
      });

      input.addEventListener('input', (e) => {
        if (isComposing || e.isComposing) {
          if (imeFallbackTimer) clearTimeout(imeFallbackTimer);
          imeFallbackTimer = setTimeout(() => {
            if (!isComposing) {
              searchText = input.value;
              dropdownExpanded = true;
              render(true, input.selectionStart);
            }
          }, 250);
          return;
        }
        searchText = input.value;
        dropdownExpanded = true;
        kbdIndex = 0;
        render(true, input.selectionStart);
      });

      input.addEventListener('keydown', (e) => {
        if (isComposing || e.isComposing || e.keyCode === 229) return;

        if (multiple && e.key === 'Backspace' && input.value === '' && selectedIds.length > 0) {
          e.preventDefault();
          selectedIds.pop();
          render(true, 0);
          if (onChange) onChange([...selectedIds]);
          return;
        }

        if (e.key === 'ArrowDown' && !dropdownExpanded) {
          e.preventDefault();
          dropdownExpanded = true;
          kbdIndex = 0;
          render(true, input.selectionStart);
          return;
        }

        if (!dropdownExpanded) return;
        const buttons = Array.from(dropdown.querySelectorAll('.dropdown-item'));

        if (e.key === 'ArrowDown' && buttons.length > 0) {
          e.preventDefault();
          kbdIndex = (kbdIndex + 1) % buttons.length;
          populateDropdown(dropdown, compatible, input);
        } else if (e.key === 'ArrowUp' && buttons.length > 0) {
          e.preventDefault();
          kbdIndex = (kbdIndex - 1 + buttons.length) % buttons.length;
          populateDropdown(dropdown, compatible, input);
        } else if (e.key === 'Enter' && buttons.length > 0) {
          e.preventDefault();
          buttons[kbdIndex]?.click();
        } else if (e.key === 'Escape') {
          e.preventDefault();
          e.stopPropagation();
          dropdownExpanded = false;
          dropdown.classList.add('hidden');
        }
      });
    }

    const outsideClickHandler = (e) => {
      if (!container.contains(e.target) && dropdownExpanded && stackedDialogs.length === 0) {
        dropdownExpanded = false;
        const dropdown = container.querySelector('.selector-dropdown');
        if (dropdown) dropdown.classList.add('hidden');
      }
    };
    document.addEventListener('mousedown', outsideClickHandler);

    const instance = {
      refresh() {
        const validMap = new Map(app.state.data.categories.map((c) => [c.id, c]));
        selectedIds = selectedIds.filter((id) => {
          const cat = validMap.get(id);
          if (!cat) return false;
          if (!cat.enabled && id !== retainedDisabledId) return false;
          return Domain.isCategoryCompatible(cat, getBillType());
        });
        render(false);
      },
      setSelected(idsOrSingle) {
        selectedIds = Array.isArray(idsOrSingle) ? [...idsOrSingle] : (idsOrSingle ? [idsOrSingle] : []);
        searchText = '';
        dropdownExpanded = false;
        render(false);
      },
      getSelected() {
        return multiple ? [...selectedIds] : (selectedIds[0] || null);
      },
      destroy() {
        document.removeEventListener('mousedown', outsideClickHandler);
        liveCategorySelectors.delete(instance);
      }
    };

    liveCategorySelectors.add(instance);
    render(false);
    return instance;
  }

  /* ==========================================================================
     4. 统一标签输入器组件（多选上限 10 个、光标位置感知删除、IME 保护 + 250ms 回退、下拉显式展开）
     ========================================================================== */

  const liveTagInputs = new Set();

  function mountTagInput(container, options) {
    const app = window.StarFlow.App;
    const {
      initialTagIds = [],
      retainedDisabledIds = [],
      allowCreate = true,
      maxTags = 10,
      placeholder = '输入标签搜索或新建（最多 10 个）…',
      onChange
    } = options;

    let selectedIds = [...initialTagIds];
    let queryText = '';
    let dropdownExpanded = false;
    let kbdIndex = 0;
    let cursorBeforeTagIndex = null; // 光标位于第几个已选标签之前（null 表示在文本输入框中）
    let isComposing = false;
    let imeFallbackTimer = null;
    let limitWarn = '';

    container.classList.add('tag-input-root');

    function getEnabledUnselectedTags() {
      return Domain.sortMetadataByLocale(
        app.state.data.tags.filter((t) => t.enabled && !selectedIds.includes(t.id))
      );
    }

    function render(focusText = false, caretPos = null) {
      const tagMap = new Map(app.state.data.tags.map((t) => [t.id, t]));

      container.innerHTML = `
        <div class="tag-input-box">
          ${selectedIds.map((tid, idx) => {
            const tag = tagMap.get(tid);
            if (!tag) return '';
            const cursorCls = cursorBeforeTagIndex === idx ? 'cursor-before' : '';
            return `
              <span class="tag-pill ${cursorCls}" data-pill-idx="${idx}" tabindex="0" aria-label="已选标签 ${Domain.escapeHtml(tag.name)}">
                <span class="tag-pill-dot" style="background:${tag.colorHex};"></span>
                <span>${Domain.escapeHtml(tag.name)}${tag.enabled ? '' : ' (已停用)'}</span>
                <button type="button" class="tag-pill-remove" data-remove-tag="${tid}" aria-label="移除标签 ${Domain.escapeHtml(tag.name)}">×</button>
              </span>
            `;
          }).join('')}
          <input
            type="text"
            class="tag-text-field"
            placeholder="${selectedIds.length >= maxTags ? `已达 ${maxTags} 个标签上限` : Domain.escapeHtml(placeholder)}"
            value="${Domain.escapeHtml(queryText)}"
            aria-label="标签搜索输入"
          />
          <button
            type="button"
            class="tag-dropdown-toggle"
            aria-label="${dropdownExpanded ? '收起候选标签' : '展开候选标签'}"
            title="${dropdownExpanded ? '收起候选标签' : '展开候选标签'}"
          >
            ${icon('chevronDown')}
          </button>
        </div>
        ${limitWarn ? `<div class="field-error-msg">${Domain.escapeHtml(limitWarn)}</div>` : ''}
        <div class="selector-dropdown ${dropdownExpanded ? '' : 'hidden'}" role="listbox" aria-label="标签候选列表"></div>
      `;

      const box = container.querySelector('.tag-input-box');
      const input = container.querySelector('.tag-text-field');
      const toggleBtn = container.querySelector('.tag-dropdown-toggle');
      const dropdown = container.querySelector('.selector-dropdown');

      box.addEventListener('click', (e) => {
        if (e.target === box) {
          cursorBeforeTagIndex = null;
          input.focus();
        }
      });

      container.querySelectorAll('[data-remove-tag]').forEach((btn) => {
        btn.onclick = (e) => {
          e.stopPropagation();
          removeTagById(btn.dataset.removeTag, true);
        };
      });

      // 支持点击标签胶囊定位光标，按 Backspace 删除该标签
      container.querySelectorAll('.tag-pill').forEach((pill) => {
        const idx = Number(pill.dataset.pillIdx);
        pill.addEventListener('click', (e) => {
          if (e.target.closest('[data-remove-tag]')) return;
          cursorBeforeTagIndex = idx;
          pill.focus();
        });
        pill.addEventListener('keydown', (e) => {
          if (e.key === 'Backspace' || e.key === 'Delete') {
            e.preventDefault();
            const targetId = selectedIds[idx];
            cursorBeforeTagIndex = null;
            removeTagById(targetId, true);
          } else if (e.key === 'ArrowLeft' && idx > 0) {
            e.preventDefault();
            cursorBeforeTagIndex = idx - 1;
            render(false);
            container.querySelector(`.tag-pill[data-pill-idx="${idx - 1}"]`)?.focus();
          } else if (e.key === 'ArrowRight') {
            e.preventDefault();
            if (idx + 1 < selectedIds.length) {
              cursorBeforeTagIndex = idx + 1;
              render(false);
              container.querySelector(`.tag-pill[data-pill-idx="${idx + 1}"]`)?.focus();
            } else {
              cursorBeforeTagIndex = null;
              render(true);
            }
          }
        });
      });

      toggleBtn.onclick = (e) => {
        e.stopPropagation();
        dropdownExpanded = !dropdownExpanded;
        kbdIndex = 0;
        render(dropdownExpanded);
      };

      if (dropdownExpanded) {
        populateDropdown(dropdown, input);
      }

      bindTagInputEvents(input, dropdown);

      if (focusText) {
        input.focus();
        const pos = caretPos != null ? caretPos : input.value.length;
        input.setSelectionRange(pos, pos);
      }
    }

    function populateDropdown(dropdown, inputEl) {
      const candidates = getEnabledUnselectedTags();
      const q = queryText.trim();
      const normQ = Domain.normalizeMetaName(q);

      const matched = q
        ? candidates.filter((t) => Domain.normalizeMetaName(t.name).includes(normQ))
        : candidates;

      const exactAnyEnabled = q
        ? app.state.data.tags.find((t) => t.enabled && Domain.normalizeMetaName(t.name) === normQ)
        : null;

      const listItems = matched.map((tag) => ({ kind: 'tag', tag }));
      if (allowCreate && q && !exactAnyEnabled) {
        listItems.push({ kind: 'create', rawName: q });
      }

      if (kbdIndex >= listItems.length) kbdIndex = Math.max(0, listItems.length - 1);

      if (listItems.length === 0) {
        dropdown.innerHTML = `<div style="padding:10px 12px;font-size:12.5px;color:var(--text-tertiary);">${q ? '无匹配标签' : '所有启用标签均已添加'}</div>`;
        return;
      }

      dropdown.innerHTML = listItems.map((item, idx) => {
        if (item.kind === 'tag') {
          return `
            <button type="button" class="dropdown-item ${idx === kbdIndex ? 'kbd-active' : ''}" data-tag-id="${item.tag.id}">
              <span style="display:inline-flex;align-items:center;gap:8px;">
                <span class="tag-pill-dot" style="background:${item.tag.colorHex};"></span>
                <span>${Domain.highlightMatch(item.tag.name, q)}</span>
              </span>
              <span style="font-size:11.5px;color:var(--text-tertiary);">选择</span>
            </button>
          `;
        }
        return `
          <button type="button" class="dropdown-item create-action ${idx === kbdIndex ? 'kbd-active' : ''}" data-create-tag="1">
            <span>＋ 创建“${Domain.escapeHtml(item.rawName)}”标签</span>
            <span style="font-size:11.5px;font-weight:400;color:var(--text-secondary);">Enter</span>
          </button>
        `;
      }).join('');

      dropdown.querySelectorAll('[data-tag-id]').forEach((btn) => {
        btn.onclick = () => addTagById(btn.dataset.tagId);
      });

      const createBtn = dropdown.querySelector('[data-create-tag]');
      if (createBtn) {
        createBtn.onclick = () => triggerCreateTag(q, inputEl);
      }
    }

    function triggerCreateTag(rawName, inputEl) {
      if (selectedIds.length >= maxTags) {
        limitWarn = `最多选择 ${maxTags} 个标签`;
        render(true);
        return;
      }
      const norm = Domain.normalizeMetaName(rawName);
      openTagFormDialog({
        mode: 'create',
        initialName: rawName.trim(),
        triggerEl: inputEl,
        onSaved(newTag) {
          limitWarn = '';
          queryText = '';
          dropdownExpanded = false;
          if (selectedIds.length < maxTags && !selectedIds.includes(newTag.id)) {
            selectedIds.push(newTag.id);
          }
          render(true, 0);
          if (onChange) onChange([...selectedIds]);
        },
        onCancel() {
          // 保持原输入与焦点
          render(true);
        }
      });

      const disabledConflict = app.state.data.tags.find(
        (t) => !t.enabled && Domain.normalizeMetaName(t.name) === norm
      );
      if (disabledConflict) {
        requestAnimationFrame(() => {
          const topDialog = stackedDialogs[stackedDialogs.length - 1];
          topDialog?.backdrop?.querySelector('[data-action="save"]')?.click();
        });
      }
    }

    function addTagById(tagId) {
      if (selectedIds.includes(tagId)) return;
      if (selectedIds.length >= maxTags) {
        limitWarn = `最多可添加 ${maxTags} 个标签`;
        render(true);
        return;
      }
      limitWarn = '';
      selectedIds.push(tagId);
      queryText = '';
      kbdIndex = 0;
      dropdownExpanded = false;
      render(true, 0);
      if (onChange) onChange([...selectedIds]);
    }

    function removeTagById(tagId, keepFocus) {
      limitWarn = '';
      selectedIds = selectedIds.filter((id) => id !== tagId);
      render(keepFocus, 0);
      if (onChange) onChange([...selectedIds]);
    }

    function bindTagInputEvents(input, dropdown) {
      // 中文输入法组合事件保护：组合期间绝不触发搜索、创建或 Enter 选择
      input.addEventListener('compositionstart', () => {
        isComposing = true;
        if (imeFallbackTimer) {
          clearTimeout(imeFallbackTimer);
          imeFallbackTimer = null;
        }
      });

      input.addEventListener('compositionend', () => {
        isComposing = false;
        if (imeFallbackTimer) {
          clearTimeout(imeFallbackTimer);
          imeFallbackTimer = null;
        }
        queryText = input.value;
        dropdownExpanded = Boolean(queryText.trim()) || dropdownExpanded;
        kbdIndex = 0;
        render(true, input.selectionStart);
      });

      input.addEventListener('input', (e) => {
        cursorBeforeTagIndex = null;
        if (isComposing || e.isComposing) {
          // 250ms 输入停顿回退保护：若极端环境下未收到 compositionend，也仅在停顿后且非组合态下刷新
          if (imeFallbackTimer) clearTimeout(imeFallbackTimer);
          imeFallbackTimer = setTimeout(() => {
            if (!isComposing) {
              queryText = input.value;
              dropdownExpanded = Boolean(queryText.trim());
              render(true, input.selectionStart);
            }
          }, 250);
          return;
        }
        queryText = input.value;
        dropdownExpanded = Boolean(queryText.trim());
        kbdIndex = 0;
        render(true, input.selectionStart);
      });

      input.addEventListener('keydown', (e) => {
        if (isComposing || e.isComposing || e.keyCode === 229) {
          return; // 拼音组合中按回车或退格绝不误建标签或误删已选胶囊
        }

        // 光标退格删除规则：输入框为空或光标在起始位（紧邻前序标签后）时删除最后一个标签；在普通字符中间则正常删字符
        if (e.key === 'Backspace') {
          if (input.value === '' && selectedIds.length > 0) {
            e.preventDefault();
            removeTagById(selectedIds[selectedIds.length - 1], true);
            return;
          }
          if (input.selectionStart === 0 && input.selectionEnd === 0 && selectedIds.length > 0) {
            e.preventDefault();
            removeTagById(selectedIds[selectedIds.length - 1], true);
            return;
          }
        }

        if (e.key === 'ArrowLeft' && input.selectionStart === 0 && input.selectionEnd === 0 && selectedIds.length > 0) {
          e.preventDefault();
          const targetIdx = selectedIds.length - 1;
          cursorBeforeTagIndex = targetIdx;
          render(false);
          container.querySelector(`.tag-pill[data-pill-idx="${targetIdx}"]`)?.focus();
          return;
        }

        if (e.key === 'Escape' && dropdownExpanded) {
          e.preventDefault();
          e.stopPropagation();
          dropdownExpanded = false;
          render(true, input.selectionStart);
          return;
        }

        if (dropdownExpanded) {
          const btns = Array.from(dropdown.querySelectorAll('.dropdown-item'));
          if (e.key === 'ArrowDown' && btns.length > 0) {
            e.preventDefault();
            kbdIndex = (kbdIndex + 1) % btns.length;
            populateDropdown(dropdown, input);
          } else if (e.key === 'ArrowUp' && btns.length > 0) {
            e.preventDefault();
            kbdIndex = (kbdIndex - 1 + btns.length) % btns.length;
            populateDropdown(dropdown, input);
          } else if (e.key === 'Enter' && btns.length > 0) {
            e.preventDefault();
            btns[kbdIndex]?.click();
          }
        }
      });
    }

    // 点击组件外部收起候选但保留输入文字
    const outsideClickHandler = (e) => {
      if (!container.contains(e.target) && dropdownExpanded && stackedDialogs.length === 0) {
        dropdownExpanded = false;
        const dropdown = container.querySelector('.selector-dropdown');
        if (dropdown) dropdown.classList.add('hidden');
      }
    };
    document.addEventListener('mousedown', outsideClickHandler);

    const instance = {
      refresh() {
        const validMap = new Map(app.state.data.tags.map((t) => [t.id, t]));
        selectedIds = selectedIds.filter((id) => {
          const t = validMap.get(id);
          if (!t) return false;
          if (!t.enabled && !retainedDisabledIds.includes(id)) return false;
          return true;
        });
        render(false);
      },
      setSelected(ids) {
        selectedIds = [...(ids || [])];
        queryText = '';
        dropdownExpanded = false;
        render(false);
      },
      getSelected() {
        return [...selectedIds];
      },
      destroy() {
        document.removeEventListener('mousedown', outsideClickHandler);
        liveTagInputs.delete(instance);
      }
    };

    liveTagInputs.add(instance);
    render(false);
    return instance;
  }

  function refreshAllSelectors() {
    liveCategorySelectors.forEach((inst) => inst.refresh());
    liveTagInputs.forEach((inst) => inst.refresh());
  }

  /* ==========================================================================
     5. 单日期选择日历浮层（支持年月标题直接输入跳转、禁选未来日、方向键/Enter/Esc）
     ========================================================================== */

  function openSingleDatePopover(anchorEl, { value, onSelect }) {
    closePopover(false);
    const root = document.getElementById('popoverRoot');
    const initParsed = Domain.parseYmd(value) || Domain.parseYmd(DEMO_TODAY);
    let viewYear = initParsed.y;
    let viewMonth = initParsed.m;
    let focusedDate = value || DEMO_TODAY;
    let ymError = '';

    const pop = document.createElement('div');
    pop.className = 'floating-popover';
    pop.setAttribute('role', 'dialog');
    pop.setAttribute('aria-label', '选择日期');
    root.appendChild(pop);

    function renderCal(focusActiveDay = false) {
      const firstDayWeek = new Date(viewYear, viewMonth - 1, 1).getDay(); // 0=周日..6=周六
      const totalDays = Domain.daysInMonth(viewYear, viewMonth);
      const cells = [];
      for (let i = 0; i < firstDayWeek; i++) cells.push(null);
      for (let d = 1; d <= totalDays; d++) {
        cells.push(`${viewYear}-${String(viewMonth).padStart(2, '0')}-${String(d).padStart(2, '0')}`);
      }

      pop.innerHTML = `
        <div class="cal-header">
          <button type="button" class="icon-btn" data-cal-prev="1" aria-label="上个月">${icon('chevronLeft')}</button>
          <input
            type="text"
            class="cal-ym-input"
            value="${viewYear}年${String(viewMonth).padStart(2, '0')}月"
            title="可直接输入 2026年11月 或 2026-11 回车跳转"
            aria-label="编辑年月（支持 2026年11月 或 2026-11）"
          />
          <button type="button" class="icon-btn" data-cal-next="1" aria-label="下个月">${icon('chevronRight')}</button>
        </div>
        ${ymError ? `<div class="field-error-msg" style="margin-bottom:6px;">${Domain.escapeHtml(ymError)}</div>` : ''}
        <div class="cal-weekdays">
          <span>日</span><span>一</span><span>二</span><span>三</span><span>四</span><span>五</span><span>六</span>
        </div>
        <div class="cal-days-grid">
          ${cells.map((ymd) => {
            if (!ymd) return `<span></span>`;
            const dayNum = Number(ymd.slice(8, 10));
            const isFuture = ymd > DEMO_TODAY;
            const isToday = ymd === DEMO_TODAY;
            const isSelected = ymd === value;
            return `
              <button
                type="button"
                class="cal-day-btn ${isToday ? 'today' : ''} ${isSelected ? 'selected' : ''}"
                data-ymd="${ymd}"
                ${isFuture ? 'disabled title="未来日期不可选"' : ''}
              >${dayNum}</button>
            `;
          }).join('')}
        </div>
        <div class="cal-shortcuts">
          <div style="display:flex;gap:4px;">
            <button type="button" class="btn btn-sm btn-ghost" data-quick="${DEMO_TODAY}">今天</button>
            <button type="button" class="btn btn-sm btn-ghost" data-quick="${Domain.addDays(DEMO_TODAY, -1)}">昨天</button>
            <button type="button" class="btn btn-sm btn-ghost" data-quick="${Domain.addDays(DEMO_TODAY, -2)}">前天</button>
          </div>
          <span style="font-size:11px;color:var(--text-tertiary);">方向键切换</span>
        </div>
      `;

      positionFloatingElement(pop, anchorEl.getBoundingClientRect(), 286, 320);

      pop.querySelector('[data-cal-prev]').onclick = () => {
        const prev = Domain.addMonths({ year: viewYear, month: viewMonth }, -1);
        viewYear = prev.year;
        viewMonth = prev.month;
        ymError = '';
        renderCal(false);
      };

      pop.querySelector('[data-cal-next]').onclick = () => {
        const next = Domain.addMonths({ year: viewYear, month: viewMonth }, 1);
        viewYear = next.year;
        viewMonth = next.month;
        ymError = '';
        renderCal(false);
      };

      const ymInput = pop.querySelector('.cal-ym-input');
      const applyYmJump = () => {
        const parsed = Domain.parseEditableYearMonth(ymInput.value);
        if (!parsed) {
          ymError = '请输入如“2026年11月”或“2026-11”';
          renderCal(false);
          return;
        }
        ymError = '';
        viewYear = parsed.year;
        viewMonth = parsed.month;
        focusedDate = `${viewYear}-${String(viewMonth).padStart(2, '0')}-01`;
        if (focusedDate > DEMO_TODAY) focusedDate = DEMO_TODAY;
        renderCal(true);
      };

      ymInput.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
          e.preventDefault();
          applyYmJump();
        }
      });
      ymInput.addEventListener('change', applyYmJump);

      pop.querySelectorAll('[data-ymd]').forEach((btn) => {
        btn.onclick = () => {
          onSelect(btn.dataset.ymd);
          closePopover(true);
        };
      });

      pop.querySelectorAll('[data-quick]').forEach((btn) => {
        btn.onclick = () => {
          onSelect(btn.dataset.quick);
          closePopover(true);
        };
      });

      if (focusActiveDay) {
        const targetBtn = pop.querySelector(`[data-ymd="${focusedDate}"]`) || pop.querySelector('[data-ymd]:not([disabled])');
        targetBtn?.focus();
      }
    }

    const onKeyDown = (e) => {
      if (document.activeElement && document.activeElement.classList.contains('cal-ym-input')) return;
      let delta = 0;
      if (e.key === 'ArrowLeft') delta = -1;
      else if (e.key === 'ArrowRight') delta = 1;
      else if (e.key === 'ArrowUp') delta = -7;
      else if (e.key === 'ArrowDown') delta = 7;

      if (delta !== 0) {
        e.preventDefault();
        let cand = Domain.addDays(focusedDate, delta);
        if (cand > DEMO_TODAY) cand = DEMO_TODAY;
        focusedDate = cand;
        const cp = Domain.parseYmd(cand);
        viewYear = cp.y;
        viewMonth = cp.m;
        renderCal(true);
      } else if (e.key === 'Enter' && document.activeElement?.dataset?.ymd) {
        e.preventDefault();
        onSelect(document.activeElement.dataset.ymd);
        closePopover(true);
      }
    };

    const onDocDown = (e) => {
      if (!pop.contains(e.target) && !anchorEl.contains(e.target)) {
        closePopover(false);
      }
    };

    pop.addEventListener('keydown', onKeyDown);
    setTimeout(() => document.addEventListener('mousedown', onDocDown), 0);

    activePopoverCleanup = (restoreFocus) => {
      document.removeEventListener('mousedown', onDocDown);
      if (restoreFocus && anchorEl) anchorEl.focus();
    };

    renderCal(true);
  }

  /* ==========================================================================
     6. 可选时间轮盘浮层（支持滚轮、指针拖动、方向键、此刻、清除为“仅日期”）
     ========================================================================== */

  function openTimeWheelPopover(anchorEl, { value, onConfirm }) {
    closePopover(false);
    const root = document.getElementById('popoverRoot');

    let curHour = 12;
    let curMin = 30;
    if (value && /^\d{2}:\d{2}$/.test(value)) {
      const [h, m] = value.split(':').map(Number);
      curHour = h;
      curMin = m;
    } else {
      const [nh, nm] = DEMO_NOW_TIME.split(':').map(Number);
      curHour = nh;
      curMin = nm;
    }

    const pop = document.createElement('div');
    pop.className = 'floating-popover wheel-popover';
    pop.setAttribute('role', 'dialog');
    pop.setAttribute('aria-label', '选择时间');
    root.appendChild(pop);

    const hours = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0'));
    const mins = Array.from({ length: 60 }, (_, i) => String(i).padStart(2, '0'));

    pop.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:4px;">
        <span style="font-size:13.5px;font-weight:600;">选择时间（时 : 分）</span>
        <span class="num" id="wheelLivePreview" style="font-size:13px;color:var(--brand);font-weight:600;"></span>
      </div>
      <div class="wheel-columns">
        <div class="wheel-highlight-band"></div>
        <div class="wheel-col" id="wheelHourCol" tabindex="0" aria-label="小时轮盘（上下键或滚轮调整）">
          ${hours.map((h, i) => `<button type="button" class="wheel-item" data-h="${i}" tabindex="-1">${h} 时</button>`).join('')}
        </div>
        <div class="wheel-col" id="wheelMinCol" tabindex="0" aria-label="分钟轮盘（上下键或滚轮调整）">
          ${mins.map((m, i) => `<button type="button" class="wheel-item" data-m="${i}" tabindex="-1">${m} 分</button>`).join('')}
        </div>
      </div>
      <div class="wheel-actions">
        <div style="display:flex;gap:4px;">
          <button type="button" class="btn btn-sm btn-ghost" data-wheel-now="1">此刻</button>
          <button type="button" class="btn btn-sm btn-ghost" data-wheel-clear="1" style="color:var(--expense);">清除时间</button>
        </div>
        <div style="display:flex;gap:6px;">
          <button type="button" class="btn btn-sm" data-wheel-cancel="1">取消</button>
          <button type="button" class="btn btn-sm btn-primary" data-wheel-ok="1">确定</button>
        </div>
      </div>
    `;

    positionFloatingElement(pop, anchorEl.getBoundingClientRect(), 268, 290);

    const hourCol = pop.querySelector('#wheelHourCol');
    const minCol = pop.querySelector('#wheelMinCol');
    const previewEl = pop.querySelector('#wheelLivePreview');
    const ITEM_H = 36;

    function syncVisuals(scrollSmooth = false) {
      previewEl.textContent = `${String(curHour).padStart(2, '0')}:${String(curMin).padStart(2, '0')}`;
      hourCol.querySelectorAll('.wheel-item').forEach((el) => {
        el.classList.toggle('selected', Number(el.dataset.h) === curHour);
      });
      minCol.querySelectorAll('.wheel-item').forEach((el) => {
        el.classList.toggle('selected', Number(el.dataset.m) === curMin);
      });
      hourCol.scrollTo({ top: curHour * ITEM_H, behavior: scrollSmooth ? 'smooth' : 'auto' });
      minCol.scrollTo({ top: curMin * ITEM_H, behavior: scrollSmooth ? 'smooth' : 'auto' });
    }

    function bindWheelInteractions(colEl, maxVal, getter, setter, otherColEl) {
      colEl.addEventListener('wheel', (e) => {
        e.preventDefault();
        const step = e.deltaY > 0 ? 1 : -1;
        setter((getter() + step + maxVal) % maxVal);
        syncVisuals(false);
      }, { passive: false });

      // 鼠标拖动轮盘
      let dragging = false;
      let startY = 0;
      let startVal = 0;
      colEl.addEventListener('pointerdown', (e) => {
        if (e.target.closest('button.wheel-item')) {
          // 允许点击或拖动
        }
        dragging = true;
        startY = e.clientY;
        startVal = getter();
      });
      window.addEventListener('pointermove', (e) => {
        if (!dragging) return;
        const dy = startY - e.clientY;
        const deltaSteps = Math.round(dy / 22);
        const next = Math.min(maxVal - 1, Math.max(0, startVal + deltaSteps));
        if (next !== getter()) {
          setter(next);
          syncVisuals(false);
        }
      });
      window.addEventListener('pointerup', () => {
        dragging = false;
      });

      colEl.addEventListener('keydown', (e) => {
        if (e.key === 'ArrowUp') {
          e.preventDefault();
          setter((getter() - 1 + maxVal) % maxVal);
          syncVisuals(false);
        } else if (e.key === 'ArrowDown') {
          e.preventDefault();
          setter((getter() + 1) % maxVal);
          syncVisuals(false);
        } else if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
          e.preventDefault();
          otherColEl.focus();
        } else if (e.key === 'Enter') {
          e.preventDefault();
          confirmSelection();
        }
      });
    }

    hourCol.querySelectorAll('.wheel-item').forEach((btn) => {
      btn.onclick = () => {
        curHour = Number(btn.dataset.h);
        syncVisuals(true);
      };
    });
    minCol.querySelectorAll('.wheel-item').forEach((btn) => {
      btn.onclick = () => {
        curMin = Number(btn.dataset.m);
        syncVisuals(true);
      };
    });

    bindWheelInteractions(hourCol, 24, () => curHour, (v) => { curHour = v; }, minCol);
    bindWheelInteractions(minCol, 60, () => curMin, (v) => { curMin = v; }, hourCol);

    function confirmSelection() {
      onConfirm(`${String(curHour).padStart(2, '0')}:${String(curMin).padStart(2, '0')}`);
      closePopover(true);
    }

    pop.querySelector('[data-wheel-now]').onclick = () => {
      const [nh, nm] = DEMO_NOW_TIME.split(':').map(Number);
      curHour = nh;
      curMin = nm;
      syncVisuals(true);
    };

    pop.querySelector('[data-wheel-clear]').onclick = () => {
      onConfirm(null); // 清除后标记仅日期
      closePopover(true);
    };

    pop.querySelector('[data-wheel-cancel]').onclick = () => closePopover(true);
    pop.querySelector('[data-wheel-ok]').onclick = confirmSelection;

    const onDocDown = (e) => {
      if (!pop.contains(e.target) && !anchorEl.contains(e.target)) {
        closePopover(false);
      }
    };
    setTimeout(() => document.addEventListener('mousedown', onDocDown), 0);

    activePopoverCleanup = (restoreFocus) => {
      document.removeEventListener('mousedown', onDocDown);
      if (restoreFocus && anchorEl) anchorEl.focus();
    };

    syncVisuals(false);
    hourCol.focus();
  }

  /* ==========================================================================
     7. 居中一体化双日历日期范围弹层（可编辑年月标题、固定 6 行高度、跨月圆角连续、反向清空双端点、底部单行已选展示）
     ========================================================================== */

  function openDualRangeCalendarModal({ initialRange, onApply, triggerEl }) {
    // initialRange: { start: 'YYYY-MM-DD', end: 'YYYY-MM-DD' } | null
    let draftStart = initialRange?.start || null;
    let draftEnd = initialRange?.end || null;
    let reverseResetPrompt = '';
    let ymEditError = '';

    const todayP = Domain.parseYmd(DEMO_TODAY);
    let leftYm = Domain.addMonths({ year: todayP.y, month: todayP.m }, -1);
    let rightYm = { year: todayP.y, month: todayP.m };

    if (draftStart && draftEnd) {
      const sp = Domain.parseYmd(draftStart);
      const ep = Domain.parseYmd(draftEnd);
      if (sp && ep) {
        if (sp.y === ep.y && sp.m === ep.m) {
          rightYm = { year: ep.y, month: ep.m };
          leftYm = Domain.addMonths(rightYm, -1);
        } else {
          leftYm = { year: sp.y, month: sp.m };
          rightYm = { year: ep.y, month: ep.m };
        }
      }
    }

    let focusedYmd = draftEnd || draftStart || DEMO_TODAY;

    function isDraftApplicable() {
      // 反向重置后双端点已清空，需重新选择起点（或显式点击“清空”以恢复全范围）
      if (reverseResetPrompt) return false;
      if (!draftStart && !draftEnd) return true;
      if (draftStart && draftEnd && draftStart <= draftEnd) return true;
      return false;
    }

    function handleDayClick(clickedYmd) {
      ymEditError = '';

      // 1. 当前无起点：设置起点
      if (!draftStart && !draftEnd) {
        draftStart = clickedYmd;
        draftEnd = null;
        reverseResetPrompt = '';
        return;
      }

      // 2. 已选起点、等待终点
      if (draftStart && !draftEnd) {
        if (clickedYmd < draftStart) {
          // 反向选择：直接清空双端点，并提示“请重新选择起点”
          draftStart = null;
          draftEnd = null;
          reverseResetPrompt = '请重新选择起点';
          return;
        }
        draftEnd = clickedYmd;
        reverseResetPrompt = '';
        return;
      }

      // 3. 已有完整范围 [draftStart, draftEnd]
      reverseResetPrompt = '';
      if (clickedYmd < draftStart) {
        // 点击左侧日期修改起点
        draftStart = clickedYmd;
      } else if (clickedYmd > draftEnd) {
        // 点击右侧日期修改终点
        draftEnd = clickedYmd;
      } else {
        // 点击范围内部日期：清空草稿并开始新范围
        draftStart = clickedYmd;
        draftEnd = null;
      }
    }

    function renderMonthPane(ym, side) {
      const firstDow = new Date(ym.year, ym.month - 1, 1).getDay();
      const total = Domain.daysInMonth(ym.year, ym.month);
      const firstOfMonth = `${ym.year}-${String(ym.month).padStart(2, '0')}-01`;
      const lastOfMonth = `${ym.year}-${String(ym.month).padStart(2, '0')}-${String(total).padStart(2, '0')}`;

      const cells = [];
      for (let i = 0; i < firstDow; i++) cells.push(null);
      for (let d = 1; d <= total; d++) {
        cells.push(`${ym.year}-${String(ym.month).padStart(2, '0')}-${String(d).padStart(2, '0')}`);
      }
      // 固定补齐 6 行（42 格），确保不同月份行数差异绝不导致底部按钮跳动
      while (cells.length < 42) cells.push(null);

      return `
        <div class="dual-cal-pane" data-side="${side}">
          <div class="cal-header">
            <button type="button" class="icon-btn" data-nav="${side}:-1" aria-label="${side === 'left' ? '左日历上月' : '右日历上月'}">${icon('chevronLeft')}</button>
            <input
              type="text"
              class="cal-ym-input"
              data-ym-side="${side}"
              value="${ym.year}年${String(ym.month).padStart(2, '0')}月"
              title="可直接输入 2026年10月 或 2026-10 回车跳转"
              aria-label="${side === 'left' ? '编辑左侧年月' : '编辑右侧年月'}"
            />
            <button type="button" class="icon-btn" data-nav="${side}:1" aria-label="${side === 'left' ? '左日历下月' : '右日历下月'}">${icon('chevronRight')}</button>
          </div>
          <div class="cal-weekdays" style="grid-template-columns:repeat(7,38px);">
            <span>日</span><span>一</span><span>二</span><span>三</span><span>四</span><span>五</span><span>六</span>
          </div>
          <div class="dual-cal-days-grid">
            ${cells.map((ymd, cellIdx) => {
              if (!ymd) return `<span class="cal-range-cell"></span>`;
              const dayNum = Number(ymd.slice(8, 10));
              const isFuture = ymd > DEMO_TODAY;
              const isToday = ymd === DEMO_TODAY;
              const isStart = draftStart === ymd;
              const isEnd = draftEnd === ymd;
              const hasFullRange = Boolean(draftStart && draftEnd && draftStart <= draftEnd);
              const inRibbon = hasFullRange && ymd >= draftStart && ymd <= draftEnd;

              const cellClasses = ['cal-range-cell'];
              if (inRibbon) {
                cellClasses.push('in-range');
                if (isStart && isEnd) cellClasses.push('range-single');
                else if (isStart) cellClasses.push('range-start');
                else if (isEnd) cellClasses.push('range-end');

                if (cellIdx % 7 === 0) cellClasses.push('row-first');
                if (cellIdx % 7 === 6) cellClasses.push('row-last');
                if (ymd === lastOfMonth && ymd < draftEnd) cellClasses.push('month-last-in-range');
                if (ymd === firstOfMonth && ymd > draftStart) cellClasses.push('month-first-in-range');
              }

              return `
                <div class="${cellClasses.join(' ')}">
                  <button
                    type="button"
                    class="cal-day-btn ${isToday ? 'today' : ''} ${(isStart || isEnd) ? 'selected' : ''}"
                    data-range-ymd="${ymd}"
                    ${isFuture ? 'disabled title="未来日期不可选"' : ''}
                  >${dayNum}</button>
                </div>
              `;
            }).join('')}
          </div>
        </div>
      `;
    }

    function renderSummaryLineHtml() {
      if (ymEditError) {
        return `<span class="dual-cal-prompt-warn">${Domain.escapeHtml(ymEditError)}</span>`;
      }
      if (reverseResetPrompt) {
        return `<span class="dual-cal-prompt-warn">${Domain.escapeHtml(reverseResetPrompt)}</span>`;
      }
      if (draftStart && draftEnd) {
        return `<span>已选：<strong>${Domain.formatChineseDate(draftStart)} → ${Domain.formatChineseDate(draftEnd)}</strong></span>`;
      }
      if (draftStart && !draftEnd) {
        return `<span>已选：<strong>${Domain.formatChineseDate(draftStart)}</strong> → <span style="color:var(--brand);">请选择终点（再次点击起点可选单日）</span></span>`;
      }
      return `<span style="color:var(--text-secondary);">已选：全范围（未限制起止日期，点击“应用日期范围”生效）</span>`;
    }

    openModal({
      sizeClass: 'modal-lg',
      triggerEl,
      html: `<div id="dualCalInner"></div>`,
      onRequestClose: () => closeModal(true),
      onMount(dialog) {
        const container = dialog.querySelector('#dualCalInner');

        function repaint(focusCalendarDay = false) {
          container.innerHTML = `
            <div class="modal-header">
              <div style="display:flex;align-items:center;gap:10px;">
                <h3 class="modal-title">选择日期范围</h3>
                <span style="font-size:12px;color:var(--text-tertiary);">草稿修改仅在点击“应用日期范围”后生效</span>
              </div>
              <div style="display:flex;align-items:center;gap:8px;">
                <button type="button" class="btn btn-sm btn-ghost" id="btnRangeClearDraft">清空</button>
                <button type="button" class="icon-btn" id="btnRangeCloseX" aria-label="取消并关闭">${icon('close')}</button>
              </div>
            </div>
            <div class="modal-body">
              <div class="dual-cal-grid-wrap">
                ${renderMonthPane(leftYm, 'left')}
                ${renderMonthPane(rightYm, 'right')}
              </div>

              <!-- 底部只显示一行已选范围或重置提示 -->
              <div class="dual-cal-summary-line" role="status">
                ${renderSummaryLineHtml()}
              </div>
            </div>
            <div class="modal-footer">
              <button type="button" class="btn" id="btnRangeCancel">取消</button>
              <button type="button" class="btn btn-primary" id="btnRangeApply" ${isDraftApplicable() ? '' : 'disabled'}>应用日期范围</button>
            </div>
          `;

          container.querySelectorAll('[data-nav]').forEach((btn) => {
            btn.onclick = () => {
              ymEditError = '';
              const [side, deltaStr] = btn.dataset.nav.split(':');
              const delta = Number(deltaStr);
              if (side === 'left') {
                const cand = Domain.addMonths(leftYm, delta);
                const candKey = cand.year * 12 + cand.month;
                const rightKey = rightYm.year * 12 + rightYm.month;
                if (candKey >= rightKey) {
                  leftYm = cand;
                  rightYm = Domain.addMonths(cand, 1);
                } else {
                  leftYm = cand;
                }
              } else {
                const cand = Domain.addMonths(rightYm, delta);
                const candKey = cand.year * 12 + cand.month;
                const leftKey = leftYm.year * 12 + leftYm.month;
                if (candKey <= leftKey) {
                  rightYm = cand;
                  leftYm = Domain.addMonths(cand, -1);
                } else {
                  rightYm = cand;
                }
              }
              repaint(false);
            };
          });

          container.querySelectorAll('[data-ym-side]').forEach((inp) => {
            const commitYmEdit = () => {
              const parsed = Domain.parseEditableYearMonth(inp.value);
              if (!parsed) {
                ymEditError = '年月格式示例：2026年10月 或 2026-10';
                repaint(false);
                return;
              }
              ymEditError = '';
              const side = inp.dataset.ymSide;
              const pKey = parsed.year * 12 + parsed.month;
              if (side === 'left') {
                leftYm = parsed;
                if (pKey >= rightYm.year * 12 + rightYm.month) {
                  rightYm = Domain.addMonths(parsed, 1);
                }
              } else {
                rightYm = parsed;
                if (pKey <= leftYm.year * 12 + leftYm.month) {
                  leftYm = Domain.addMonths(parsed, -1);
                }
              }
              repaint(false);
            };
            inp.addEventListener('keydown', (e) => {
              if (e.key === 'Enter') {
                e.preventDefault();
                commitYmEdit();
              }
            });
            inp.addEventListener('change', commitYmEdit);
          });

          container.querySelectorAll('[data-range-ymd]').forEach((btn) => {
            btn.onclick = () => {
              focusedYmd = btn.dataset.rangeYmd;
              handleDayClick(focusedYmd);
              repaint(true);
            };
          });

          // “清空”只清空双日历草稿，不立即修改外部图表和列表
          container.querySelector('#btnRangeClearDraft').onclick = () => {
            draftStart = null;
            draftEnd = null;
            reverseResetPrompt = '';
            ymEditError = '';
            repaint(false);
          };

          container.querySelector('#btnRangeCloseX').onclick = () => closeModal(true);
          container.querySelector('#btnRangeCancel').onclick = () => closeModal(true);

          container.querySelector('#btnRangeApply').onclick = () => {
            if (!isDraftApplicable()) return;
            const nextRange = (draftStart && draftEnd) ? { start: draftStart, end: draftEnd } : null;
            closeModal(true);
            onApply(nextRange);
          };

          if (focusCalendarDay) {
            container.querySelector(`[data-range-ymd="${focusedYmd}"]`)?.focus();
          }
        }

        dialog.addEventListener('keydown', (e) => {
          if (document.activeElement && document.activeElement.classList.contains('cal-ym-input')) return;
          let delta = 0;
          if (e.key === 'ArrowLeft') delta = -1;
          else if (e.key === 'ArrowRight') delta = 1;
          else if (e.key === 'ArrowUp') delta = -7;
          else if (e.key === 'ArrowDown') delta = 7;
          if (delta !== 0) {
            e.preventDefault();
            let cand = Domain.addDays(focusedYmd, delta);
            if (cand > DEMO_TODAY) cand = DEMO_TODAY;
            focusedYmd = cand;
            const cp = Domain.parseYmd(cand);
            const cKey = cp.y * 12 + cp.m;
            if (cKey < leftYm.year * 12 + leftYm.month) {
              leftYm = { year: cp.y, month: cp.m };
              rightYm = Domain.addMonths(leftYm, 1);
            } else if (cKey > rightYm.year * 12 + rightYm.month) {
              rightYm = { year: cp.y, month: cp.m };
              leftYm = Domain.addMonths(rightYm, -1);
            }
            repaint(true);
          }
        });

        repaint(false);
      }
    });
  }

  /* ==========================================================================
     8. 分类与标签管理居中弹层（含引用笔数、停用保护、删除前影响摘要与替代迁移）
     ========================================================================== */

  function openMetadataManagerModal(initialTab = 'categories', highlightId = null, triggerEl = null) {
    const app = window.StarFlow.App;
    let activeTab = initialTab;

    openModal({
      sizeClass: 'modal-lg',
      triggerEl,
      html: `<div id="metaMgrInner" style="display:flex;flex-direction:column;max-height:calc(100vh - 64px);"></div>`,
      onRequestClose: () => {
        closeModal(true);
        app.reconcileEntryAfterMetadataModal();
      },
      onMount(dialog) {
        const wrap = dialog.querySelector('#metaMgrInner');

        function renderMgr() {
          const { catCounts, tagCounts } = Domain.computeUsageCounts(app.state.data.bills);
          const sortedCats = Domain.sortMetadataByLocale(app.state.data.categories);
          const sortedTags = Domain.sortMetadataByLocale(app.state.data.tags);
          const settings = app.state.data.settings;

          const enabledIncomeCats = sortedCats.filter((c) => c.enabled && Domain.isCategoryCompatible(c, 'INCOME'));
          const enabledExpenseCats = sortedCats.filter((c) => c.enabled && Domain.isCategoryCompatible(c, 'EXPENSE'));

          wrap.innerHTML = `
            <div class="modal-header">
              <div style="display:flex;align-items:center;gap:14px;">
                <h3 class="modal-title">分类与标签管理</h3>
                <div class="segmented-control">
                  <button type="button" class="seg-btn ${activeTab === 'categories' ? 'active' : ''}" data-mgr-tab="categories">分类管理 (${sortedCats.length})</button>
                  <button type="button" class="seg-btn ${activeTab === 'tags' ? 'active' : ''}" data-mgr-tab="tags">标签管理 (${sortedTags.length})</button>
                </div>
              </div>
              <button type="button" class="icon-btn" id="btnCloseMetaMgr" aria-label="关闭分类与标签管理">${icon('close')}</button>
            </div>

            <div class="modal-body" style="display:flex;flex-direction:column;gap:14px;">
              ${activeTab === 'categories' ? `
                <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;padding:10px 14px;border-radius:12px;background:var(--content-bg);border:1px solid var(--border);">
                  <div style="display:flex;flex-wrap:wrap;align-items:center;gap:12px;font-size:12.5px;">
                    <span>默认支出分类：
                      <select id="selDefaultExpenseCat" class="select-input" style="width:auto;height:30px;padding:0 8px;display:inline-block;">
                        ${enabledExpenseCats.map((c) => `<option value="${c.id}" ${c.id === settings.defaultExpenseCategoryId ? 'selected' : ''}>${Domain.escapeHtml(c.name)}</option>`).join('')}
                      </select>
                    </span>
                    <span>默认收入分类：
                      <select id="selDefaultIncomeCat" class="select-input" style="width:auto;height:30px;padding:0 8px;display:inline-block;">
                        ${enabledIncomeCats.map((c) => `<option value="${c.id}" ${c.id === settings.defaultIncomeCategoryId ? 'selected' : ''}>${Domain.escapeHtml(c.name)}</option>`).join('')}
                      </select>
                    </span>
                  </div>
                  <button type="button" class="btn btn-sm btn-primary" id="btnMgrNewCategory">＋ 新增分类</button>
                </div>

                <div class="data-table-wrap">
                  <table class="data-table">
                    <thead>
                      <tr>
                        <th>分类名称</th>
                        <th>适用范围</th>
                        <th>状态</th>
                        <th>引用账单数</th>
                        <th style="text-align:right;">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      ${sortedCats.map((cat) => {
                        const refCount = catCounts[cat.id] || 0;
                        const isDef = cat.id === settings.defaultIncomeCategoryId || cat.id === settings.defaultExpenseCategoryId;
                        const scopeText = cat.scope === 'EXPENSE' ? '支出' : (cat.scope === 'INCOME' ? '收入' : '通用');
                        const hlStyle = highlightId === cat.id ? 'background:var(--brand-soft);' : '';
                        return `
                          <tr style="${hlStyle}">
                            <td>
                              <span style="display:inline-flex;align-items:center;gap:8px;font-weight:500;">
                                <span class="cat-card-icon" style="width:26px;height:26px;background:${cat.colorHex}18;color:${cat.colorHex};">${icon(cat.iconKey)}</span>
                                <span>${Domain.escapeHtml(cat.name)}</span>
                                ${isDef ? `<span class="mini-tag-chip" style="color:var(--brand);border-color:var(--brand-border);background:var(--brand-subtle);">默认保护</span>` : ''}
                              </span>
                            </td>
                            <td>${scopeText}</td>
                            <td>
                              <span class="status-badge ${cat.enabled ? 'valid' : 'duplicate'}">${cat.enabled ? '已启用' : '已停用'}</span>
                            </td>
                            <td class="num">${refCount} 笔</td>
                            <td style="text-align:right;">
                              <button type="button" class="link-btn" data-edit-cat="${cat.id}">编辑</button>
                              <button type="button" class="link-btn" data-toggle-cat="${cat.id}" ${isDef ? 'disabled title="默认分类禁止停用"' : ''}>${cat.enabled ? '停用' : '启用'}</button>
                              <button type="button" class="link-btn" style="color:${isDef ? 'var(--text-placeholder)' : 'var(--error)'};" data-del-cat="${cat.id}" ${isDef ? 'disabled title="默认分类禁止删除"' : ''}>删除</button>
                            </td>
                          </tr>
                        `;
                      }).join('')}
                    </tbody>
                  </table>
                </div>
              ` : `
                <div style="display:flex;align-items:center;justify-content:space-between;">
                  <span style="font-size:12.5px;color:var(--text-secondary);">标签与分类相互独立，可跨分类自由组合（单笔最多 10 个）。</span>
                  <button type="button" class="btn btn-sm btn-primary" id="btnMgrNewTag">＋ 新增标签</button>
                </div>

                <div class="data-table-wrap">
                  <table class="data-table">
                    <thead>
                      <tr>
                        <th>标签名称</th>
                        <th>状态</th>
                        <th>引用账单数</th>
                        <th style="text-align:right;">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      ${sortedTags.map((tag) => {
                        const refCount = tagCounts[tag.id] || 0;
                        const hlStyle = highlightId === tag.id ? 'background:var(--brand-soft);' : '';
                        return `
                          <tr style="${hlStyle}">
                            <td>
                              <span style="display:inline-flex;align-items:center;gap:8px;font-weight:500;">
                                <span class="tag-pill-dot" style="width:9px;height:9px;background:${tag.colorHex};"></span>
                                <span>${Domain.escapeHtml(tag.name)}</span>
                              </span>
                            </td>
                            <td>
                              <span class="status-badge ${tag.enabled ? 'valid' : 'duplicate'}">${tag.enabled ? '已启用' : '已停用'}</span>
                            </td>
                            <td class="num">${refCount} 笔</td>
                            <td style="text-align:right;">
                              <button type="button" class="link-btn" data-edit-tag="${tag.id}">编辑</button>
                              <button type="button" class="link-btn" data-toggle-tag="${tag.id}">${tag.enabled ? '停用' : '启用'}</button>
                              <button type="button" class="link-btn" style="color:var(--error);" data-del-tag="${tag.id}">删除</button>
                            </td>
                          </tr>
                        `;
                      }).join('')}
                    </tbody>
                  </table>
                </div>
              `}
            </div>

            <div class="modal-footer">
              <button type="button" class="btn btn-primary" id="btnDoneMetaMgr">完成</button>
            </div>
          `;

          wrap.querySelectorAll('[data-mgr-tab]').forEach((b) => {
            b.onclick = () => {
              activeTab = b.dataset.mgrTab;
              highlightId = null;
              renderMgr();
            };
          });

          const closeFn = () => {
            closeModal(true);
            app.reconcileEntryAfterMetadataModal();
          };
          wrap.querySelector('#btnCloseMetaMgr').onclick = closeFn;
          wrap.querySelector('#btnDoneMetaMgr').onclick = closeFn;

          if (activeTab === 'categories') {
            wrap.querySelector('#selDefaultExpenseCat').onchange = (e) => {
              settings.defaultExpenseCategoryId = e.target.value;
              app.onMetadataMutated();
              renderMgr();
            };
            wrap.querySelector('#selDefaultIncomeCat').onchange = (e) => {
              settings.defaultIncomeCategoryId = e.target.value;
              app.onMetadataMutated();
              renderMgr();
            };
            wrap.querySelector('#btnMgrNewCategory').onclick = (e) => {
              openCategoryFormDialog({
                mode: 'create',
                triggerEl: e.currentTarget,
                onSaved() { renderMgr(); }
              });
            };
            wrap.querySelectorAll('[data-edit-cat]').forEach((btn) => {
              btn.onclick = () => {
                const cat = app.state.data.categories.find((c) => c.id === btn.dataset.editCat);
                if (!cat) return;
                openCategoryFormDialog({
                  mode: 'edit',
                  editingCategory: cat,
                  triggerEl: btn,
                  onSaved() { renderMgr(); }
                });
              };
            });
            wrap.querySelectorAll('[data-toggle-cat]').forEach((btn) => {
              btn.onclick = () => {
                const cat = app.state.data.categories.find((c) => c.id === btn.dataset.toggleCat);
                if (!cat) return;
                cat.enabled = !cat.enabled;
                app.onMetadataMutated();
                renderMgr();
                app.showToast(`分类“${cat.name}”已${cat.enabled ? '启用' : '停用'}`);
              };
            });
            wrap.querySelectorAll('[data-del-cat]').forEach((btn) => {
              btn.onclick = () => {
                const cat = app.state.data.categories.find((c) => c.id === btn.dataset.delCat);
                if (cat) openDeleteCategoryConfirm(cat, btn, renderMgr);
              };
            });
          } else {
            wrap.querySelector('#btnMgrNewTag').onclick = (e) => {
              openTagFormDialog({
                mode: 'create',
                triggerEl: e.currentTarget,
                onSaved() { renderMgr(); }
              });
            };
            wrap.querySelectorAll('[data-edit-tag]').forEach((btn) => {
              btn.onclick = () => {
                const tag = app.state.data.tags.find((t) => t.id === btn.dataset.editTag);
                if (!tag) return;
                openTagFormDialog({
                  mode: 'edit',
                  editingTag: tag,
                  triggerEl: btn,
                  onSaved() { renderMgr(); }
                });
              };
            });
            wrap.querySelectorAll('[data-toggle-tag]').forEach((btn) => {
              btn.onclick = () => {
                const tag = app.state.data.tags.find((t) => t.id === btn.dataset.toggleTag);
                if (!tag) return;
                tag.enabled = !tag.enabled;
                app.onMetadataMutated();
                renderMgr();
                app.showToast(`标签“${tag.name}”已${tag.enabled ? '启用' : '停用'}`);
              };
            });
            wrap.querySelectorAll('[data-del-tag]').forEach((btn) => {
              btn.onclick = () => {
                const tag = app.state.data.tags.find((t) => t.id === btn.dataset.delTag);
                if (tag) openDeleteTagConfirm(tag, btn, renderMgr);
              };
            });
          }
        }

        renderMgr();
      }
    });
  }

  /**
   * 删除分类影响摘要与原子引用迁移确认弹层
   */
  function openDeleteCategoryConfirm(cat, triggerEl, onDone) {
    const app = window.StarFlow.App;
    const affectedBills = app.state.data.bills.filter((b) => b.categoryId === cat.id);
    const expenseRefs = affectedBills.filter((b) => b.type === 'EXPENSE');
    const incomeRefs = affectedBills.filter((b) => b.type === 'INCOME');

    const replacementExpenseCats = app.state.data.categories.filter(
      (c) => c.id !== cat.id && c.enabled && Domain.isCategoryCompatible(c, 'EXPENSE')
    );
    const replacementIncomeCats = app.state.data.categories.filter(
      (c) => c.id !== cat.id && c.enabled && Domain.isCategoryCompatible(c, 'INCOME')
    );

    const html = `
      <div class="modal-header">
        <h3 class="modal-title">删除分类影响摘要</h3>
        <button type="button" class="icon-btn" data-cancel="1" aria-label="取消">${icon('close')}</button>
      </div>
      <div class="modal-body" style="display:flex;flex-direction:column;gap:12px;">
        <div>即将删除分类“<strong>${Domain.escapeHtml(cat.name)}</strong>”。该操作不会删除任何账单记录。</div>
        <div class="surface-card" style="padding:12px 14px;box-shadow:none;">
          <div style="font-size:13px;font-weight:600;">受影响账单：<span class="num">${affectedBills.length}</span> 笔</div>
          ${affectedBills.length > 0 ? `
            <details style="margin-top:8px;font-size:12.5px;color:var(--text-secondary);">
              <summary style="cursor:pointer;color:var(--brand);">展开查看受影响账单清单</summary>
              <ul style="margin:6px 0 0;padding-left:18px;max-height:120px;overflow-y:auto;">
                ${affectedBills.map((b) => `<li>${Domain.getBillDateStr(b)} · ${Domain.escapeHtml(b.merchantOrPurpose)} (${Domain.formatSignedBillAmount(b.amountCent, b.type)})</li>`).join('')}
              </ul>
            </details>
          ` : `<div style="font-size:12px;color:var(--text-tertiary);margin-top:4px;">当前无账单引用该分类，可直接安全删除。</div>`}
        </div>

        ${expenseRefs.length > 0 ? `
          <div>
            <label class="field-label" for="selMigrateExpense">${expenseRefs.length} 笔支出账单迁移至替代分类：</label>
            <select id="selMigrateExpense" class="select-input" style="margin-top:6px;">
              ${replacementExpenseCats.map((c) => `<option value="${c.id}" ${c.id === app.state.data.settings.defaultExpenseCategoryId ? 'selected' : ''}>${Domain.escapeHtml(c.name)}</option>`).join('')}
            </select>
          </div>
        ` : ''}

        ${incomeRefs.length > 0 ? `
          <div>
            <label class="field-label" for="selMigrateIncome">${incomeRefs.length} 笔收入账单迁移至替代分类：</label>
            <select id="selMigrateIncome" class="select-input" style="margin-top:6px;">
              ${replacementIncomeCats.map((c) => `<option value="${c.id}" ${c.id === app.state.data.settings.defaultIncomeCategoryId ? 'selected' : ''}>${Domain.escapeHtml(c.name)}</option>`).join('')}
            </select>
          </div>
        ` : ''}
      </div>
      <div class="modal-footer">
        <button type="button" class="btn" data-cancel="1">取消</button>
        <button type="button" class="btn btn-danger" id="btnConfirmDeleteCat">确认迁移并删除</button>
      </div>
    `;

    openStackedDialog({
      html,
      sizeClass: 'modal-sm',
      triggerEl,
      onMount(dialog, record) {
        dialog.querySelectorAll('[data-cancel]').forEach((b) => { b.onclick = () => record.cancel(); });
        dialog.querySelector('#btnConfirmDeleteCat').onclick = () => {
          const expTarget = dialog.querySelector('#selMigrateExpense')?.value || app.state.data.settings.defaultExpenseCategoryId;
          const incTarget = dialog.querySelector('#selMigrateIncome')?.value || app.state.data.settings.defaultIncomeCategoryId;

          for (const b of affectedBills) {
            b.categoryId = b.type === 'INCOME' ? incTarget : expTarget;
          }
          app.state.data.categories = app.state.data.categories.filter((c) => c.id !== cat.id);
          app.state.billsView.query.categoryIds = app.state.billsView.query.categoryIds.filter((id) => id !== cat.id);
          app.onMetadataMutated();
          record.close(true);
          if (onDone) onDone();
          app.showToast(`已删除分类“${cat.name}”${affectedBills.length > 0 ? `并迁移 ${affectedBills.length} 笔账单` : ''}`);
        };
      }
    });
  }

  /**
   * 删除标签影响摘要与原子引用清除确认弹层
   */
  function openDeleteTagConfirm(tag, triggerEl, onDone) {
    const app = window.StarFlow.App;
    const affectedBills = app.state.data.bills.filter((b) => (b.tagIds || []).includes(tag.id));

    const html = `
      <div class="modal-header">
        <h3 class="modal-title">删除标签影响摘要</h3>
        <button type="button" class="icon-btn" data-cancel="1" aria-label="取消">${icon('close')}</button>
      </div>
      <div class="modal-body" style="display:flex;flex-direction:column;gap:12px;">
        <div>确认删除标签“<strong>${Domain.escapeHtml(tag.name)}</strong>”？</div>
        <div class="surface-card" style="padding:12px 14px;box-shadow:none;">
          <div style="font-size:13px;font-weight:600;">关联账单数：<span class="num">${affectedBills.length}</span> 笔</div>
          <div style="font-size:12px;color:var(--text-secondary);margin-top:4px;">确认后将从受影响账单中移除该标签引用，账单本身全部保留。</div>
          ${affectedBills.length > 0 ? `
            <details style="margin-top:8px;font-size:12.5px;color:var(--text-secondary);">
              <summary style="cursor:pointer;color:var(--brand);">展开查看受影响账单</summary>
              <ul style="margin:6px 0 0;padding-left:18px;max-height:120px;overflow-y:auto;">
                ${affectedBills.map((b) => `<li>${Domain.getBillDateStr(b)} · ${Domain.escapeHtml(b.merchantOrPurpose)}</li>`).join('')}
              </ul>
            </details>
          ` : ''}
        </div>
      </div>
      <div class="modal-footer">
        <button type="button" class="btn" data-cancel="1">取消</button>
        <button type="button" class="btn btn-danger" id="btnConfirmDeleteTag">确认清除引用并删除</button>
      </div>
    `;

    openStackedDialog({
      html,
      sizeClass: 'modal-sm',
      triggerEl,
      onMount(dialog, record) {
        dialog.querySelectorAll('[data-cancel]').forEach((b) => { b.onclick = () => record.cancel(); });
        dialog.querySelector('#btnConfirmDeleteTag').onclick = () => {
          for (const b of affectedBills) {
            b.tagIds = (b.tagIds || []).filter((id) => id !== tag.id);
          }
          app.state.data.tags = app.state.data.tags.filter((t) => t.id !== tag.id);
          app.state.billsView.query.tagIds = app.state.billsView.query.tagIds.filter((id) => id !== tag.id);
          app.onMetadataMutated();
          record.close(true);
          if (onDone) onDone();
          app.showToast(`已删除标签“${tag.name}”`);
        };
      }
    });
  }

  window.StarFlow.Components = {
    closePopover,
    openModal,
    closeModal,
    openStackedDialog,
    handleTopLayerEscape,
    openCategoryFormDialog,
    openTagFormDialog,
    mountCategorySelector,
    mountTagInput,
    refreshAllSelectors,
    openSingleDatePopover,
    openTimeWheelPopover,
    openDualRangeCalendarModal,
    openMetadataManagerModal
  };
})();
