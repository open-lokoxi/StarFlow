package com.starflow.ui.component;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.Category;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.ui.theme.IconLoader;
import com.starflow.ui.theme.UiTokens;

/**
 * 分类搜索选择器：按使用频次降序、同次按中文名称排序；
 * 支持按收支类型过滤（null 表示全部类型，供筛选使用）、动态创建入口与同名/停用冲突拦截。
 */
public final class CategorySelector extends JPanel {
    private final JTextField search = new JTextField();
    private final JLabel leadingIconLabel = new JLabel();
    private final JPopupMenu popup = new JPopupMenu();
    private final JList<OptionItem> list = new JList<>();
    private final DefaultListModel<OptionItem> model = new DefaultListModel<>();
    private final Timer filterTimer = new Timer(180, event -> onSearchSettled());
    private List<Category> categories = List.of();
    private Map<UUID, Integer> usageCounts = Map.of();
    private BillType billType = BillType.EXPENSE;
    private UUID selectedId;
    private boolean createEnabled;
    private boolean focusBorderEnabled;
    private Consumer<String> createRequest;
    private Consumer<String> conflictHandler;
    private BiConsumer<UUID, String> selectionChanged;
    private boolean suppressEvents;
    private boolean userTyping;
    private boolean selectionClearsAutomatically;
    private String placeholderText = "搜索或选择分类";
    private final Set<UUID> excludedIds = new LinkedHashSet<>();

    public CategorySelector() {
        super(new BorderLayout(4, 0));
        setOpaque(false);
        setBackground(UiTokens.ELEVATED_BG);
        setBorder(BorderFactory.createEmptyBorder(0, 1, 0, 1));
        filterTimer.setRepeats(false);
        search.setFont(UiTokens.uiFont(13, Font.PLAIN));
        search.setPreferredSize(new Dimension(180, UiTokens.CONTROL_HEIGHT));
        search.putClientProperty("JTextField.placeholderText", placeholderText);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { onSearchEdited(); }
            @Override public void removeUpdate(DocumentEvent event) { onSearchEdited(); }
            @Override public void changedUpdate(DocumentEvent event) { }
        });
        search.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_DOWN) {
                    if (!popup.isVisible()) {
                        open();
                    } else if (model.size() > 0) {
                        int next = Math.min(model.size() - 1, list.getSelectedIndex() + 1);
                        list.setSelectedIndex(next);
                        list.ensureIndexIsVisible(next);
                    }
                    event.consume();
                } else if (event.getKeyCode() == KeyEvent.VK_UP && popup.isVisible() && model.size() > 0) {
                    int prev = Math.max(0, list.getSelectedIndex() - 1);
                    list.setSelectedIndex(prev);
                    list.ensureIndexIsVisible(prev);
                    event.consume();
                } else if (event.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (popup.isVisible() && list.getSelectedValue() != null) {
                        activateItem(list.getSelectedValue());
                        event.consume();
                    } else if (createEnabled) {
                        refreshModel(search.getText());
                        if (model.size() == 1) {
                            activateItem(model.getElementAt(0));
                            event.consume();
                        }
                    }
                } else if (event.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    popup.setVisible(false);
                    syncSearchTextToSelected();
                }
            }
        });
        search.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { open(); }
            @Override public void focusLost(FocusEvent event) {
                filterTimer.stop();
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (!search.hasFocus()) {
                        userTyping = false;
                        if (!popup.isVisible()) {
                            syncSearchTextToSelected();
                        }
                    }
                });
            }
        });

        leadingIconLabel.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
        leadingIconLabel.setIcon(IconLoader.load("search", 15, UiTokens.TEXT_TERTIARY));
        search.putClientProperty("JTextField.leadingComponent", leadingIconLabel);

        JButton dropdown = new JButton(IconLoader.load("chevron-down", 15, UiTokens.TEXT_SECONDARY));
        dropdown.setFocusable(false);
        dropdown.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dropdown.setMargin(new java.awt.Insets(0, 0, 0, 0));
        dropdown.setPreferredSize(new Dimension(28, UiTokens.CONTROL_HEIGHT - 6));
        dropdown.putClientProperty("FlatLaf.style",
                "arc: 7; background: null; borderWidth: 0; foreground: #6E6E73; hoverBackground: #EFEFF2");
        dropdown.addActionListener(event -> {
            if (popup.isVisible()) {
                popup.setVisible(false);
            } else {
                userTyping = false;
                open();
            }
        });
        search.putClientProperty("JTextField.trailingComponent", dropdown);


        list.setModel(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Renderer());
        list.setFixedCellHeight(36);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent event) {
                activateClickedItem(event);
            }

            @Override public void mouseReleased(java.awt.event.MouseEvent event) {
                activateClickedItem(event);
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        popup.setBorder(BorderFactory.createLineBorder(UiTokens.BORDER_STRONG));
        popup.add(scroll);
        popup.setFocusable(false);
        add(search, BorderLayout.CENTER);
    }

    public void setData(List<Category> categories, Map<UUID, Integer> usageCounts) {
        this.categories = List.copyOf(categories);
        this.usageCounts = Map.copyOf(usageCounts);
        if (!userTyping) {
            syncSearchTextToSelected();
        }
        refreshModel(userTyping ? search.getText() : "");
    }

    /** 设置收支类型过滤；传 null 表示不限类型（用于账单详细页全部类型筛选）。 */
    public void setBillType(BillType type) {
        if (billType != type) {
            billType = type;
            if (billType != null && selectedId != null && !compatible(selectedId)) {
                select(null);
            } else {
                refreshModel(userTyping ? search.getText() : "");
            }
        }
    }

    public void setSelected(UUID categoryId) {
        selectedId = categoryId;
        userTyping = false;
        syncSearchTextToSelected();
        refreshModel("");
    }

    public UUID selectedId() {
        return selectedId;
    }

    public String selectedName() {
        return categories.stream().filter(category -> category.id().equals(selectedId))
                .map(Category::name).findFirst().orElse("");
    }

    public void setCreateEnabled(boolean createEnabled) {
        this.createEnabled = createEnabled;
    }

    public void setCreateRequest(Consumer<String> createRequest) {
        this.createRequest = createRequest;
    }

    public void setConflictHandler(Consumer<String> conflictHandler) {
        this.conflictHandler = conflictHandler;
    }

    public void setSelectionChanged(BiConsumer<UUID, String> selectionChanged) {
        this.selectionChanged = selectionChanged;
    }

    /** 筛选模式：选完后立即回到空白搜索态，供继续追加多个分类。默认关闭以保持原有单选行为。 */
    public void setSelectionClearsAutomatically(boolean clearsAutomatically) {
        selectionClearsAutomatically = clearsAutomatically;
    }

    /** 已选分类在候选列表中隐藏，避免重复添加。 */
    public void setExcludedIds(Set<UUID> ids) {
        excludedIds.clear();
        if (ids != null) {
            excludedIds.addAll(ids);
        }
        refreshModel(userTyping ? search.getText() : "");
    }

    /** 筛选栏使用紧凑输入外壳；默认关闭，保持表单内原有容器风格。 */
    public void setFocusBorderEnabled(boolean enabled) {
        focusBorderEnabled = enabled;
        setBorder(BorderFactory.createEmptyBorder(0, 1, 0, 1));
        search.putClientProperty("FlatLaf.style", enabled
                ? "background: #FFFFFF; borderColor: #D1D1D6; focusedBorderColor: #0071E3; focusWidth: 0"
                : null);
        search.setBorder(enabled
                ? BorderFactory.createEmptyBorder(0, 6, 0, 6)
                : javax.swing.UIManager.getBorder("TextField.border"));
        search.setOpaque(enabled);
        search.setBackground(UiTokens.ELEVATED_BG);
        if (enabled) {
            search.setMinimumSize(new Dimension(120, UiTokens.CONTROL_HEIGHT - 2));
            search.setPreferredSize(new Dimension(160, UiTokens.CONTROL_HEIGHT - 2));
        }
        search.revalidate();
        repaint();
    }
    @Override
    protected void paintComponent(Graphics g0) {
        if (focusBorderEnabled) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(UiTokens.ELEVATED_BG);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1,
                        UiTokens.RADIUS_CONTROL, UiTokens.RADIUS_CONTROL);
                g.setColor(search.hasFocus() ? UiTokens.BRAND : UiTokens.BORDER_STRONG);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1,
                        UiTokens.RADIUS_CONTROL, UiTokens.RADIUS_CONTROL);
            } finally {
                g.dispose();
            }
        }
        super.paintComponent(g0);
    }

    /** 筛选栏可设置专用占位词；默认保持记一笔/编辑弹窗文案。 */
    public void setPlaceholderText(String text) {
        placeholderText = text == null || text.isBlank() ? "搜索或选择分类" : text;
        updatePlaceholder(search.getText().strip().isEmpty());
    }

    public JTextField searchField() {
        return search;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        search.setEnabled(enabled);
        if (!enabled) {
            popup.setVisible(false);
        }
    }

    public void open() {
        refreshModel(userTyping ? search.getText() : "");
        if (model.isEmpty()) {
            popup.setVisible(false);
            return;
        }
        showPopup();
    }

    private void showPopup() {
        int popupHeight = Math.min(240, model.size() * 36 + 8);
        list.setPreferredSize(new Dimension(Math.max(240, getWidth()), popupHeight));
        if (!search.isShowing()) {
            return;
        }
        popup.show(search, 0, search.getHeight() + 4);
        search.requestFocusInWindow();
    }

    /** 供自动化测试在 headless 模式下验证搜索、创建入口与停用冲突拦截。 */
    public void simulateSearchForTest(String query) {
        suppressEvents = true;
        try {
            search.setText(query == null ? "" : query);
        } finally {
            suppressEvents = false;
        }
        userTyping = true;
        refreshModel(query);
    }

    public boolean hasCreateOptionForTest() {
        for (int i = 0; i < model.size(); i++) {
            if (model.getElementAt(i).kind() == OptionKind.CREATE) {
                return true;
            }
        }
        return false;
    }

    public boolean hasDisabledConflictForTest() {
        for (int i = 0; i < model.size(); i++) {
            if (model.getElementAt(i).kind() == OptionKind.DISABLED_CONFLICT) {
                return true;
            }
        }
        return false;
    }

    public void triggerCreateOrConflictForTest() {
        for (int i = 0; i < model.size(); i++) {
            OptionItem item = model.getElementAt(i);
            if (item.kind() == OptionKind.CREATE || item.kind() == OptionKind.DISABLED_CONFLICT) {
                activateItem(item);
                return;
            }
        }
    }

    public int candidateCountForTest() {
        int count = 0;
        for (int i = 0; i < model.size(); i++) {
            if (model.getElementAt(i).kind() == OptionKind.CATEGORY) {
                count++;
            }
        }
        return count;
    }

    public void selectFirstCandidateForTest() {
        for (int i = 0; i < model.size(); i++) {
            OptionItem item = model.getElementAt(i);
            if (item.kind() == OptionKind.CATEGORY) {
                activateItem(item);
                return;
            }
        }
    }

    private void onSearchEdited() {
        if (suppressEvents) {
            return;
        }
        userTyping = true;
        leadingIconLabel.setIcon(IconLoader.load("search", 15, UiTokens.TEXT_TERTIARY));
        filterTimer.restart();
    }

    private void onSearchSettled() {
        refreshModel(search.getText());
        if (!model.isEmpty()) {
            showPopup();
        } else {
            popup.setVisible(false);
        }
    }

    private void refreshModel(String rawQuery) {
        model.clear();
        String trimmed = rawQuery == null ? "" : rawQuery.strip();
        String query = normalizeKey(trimmed);
        List<Category> candidates = new ArrayList<>(categories.stream()
                .filter(category -> category.enabled() || category.id().equals(selectedId))
                .filter(category -> !excludedIds.contains(category.id()))
                .filter(category -> billType == null || category.scope().supports(billType))
                .filter(category -> query.isEmpty() || normalizeKey(category.name()).contains(query))
                .toList());
        Comparator<Category> order = Comparator
                .comparingInt((Category category) -> usageCounts.getOrDefault(category.id(), 0)).reversed()
                .thenComparing(DisplayNameOrder.comparator(Category::name, Category::id));
        candidates.sort(order);
        for (Category candidate : candidates) {
            model.addElement(OptionItem.ofCategory(candidate));
        }
        if (createEnabled && !trimmed.isEmpty()) {
            Category exactMatch = findExactMatch(trimmed);
            if (exactMatch == null) {
                model.addElement(OptionItem.ofCreate(trimmed));
            } else if (!exactMatch.enabled()) {
                model.addElement(OptionItem.ofDisabledConflict(exactMatch.name()));
            }
        }
        if (!model.isEmpty()) {
            list.setSelectedIndex(0);
        }
        updatePlaceholder(trimmed.isEmpty() && (selectedId == null || selectedName().isEmpty()));
    }

    private void updatePlaceholder(boolean visible) {
        search.putClientProperty("JTextField.placeholderText", visible ? placeholderText : "");
    }

    private void activateClickedItem(java.awt.event.MouseEvent event) {
        int index = list.locationToIndex(event.getPoint());
        if (index < 0 || index >= model.size()) {
            return;
        }
        java.awt.Rectangle bounds = list.getCellBounds(index, index);
        if (bounds == null || !bounds.contains(event.getPoint())) {
            return;
        }
        activateItem(model.getElementAt(index));
    }

    private Category findExactMatch(String name) {
        String key = normalizeKey(name);
        for (Category category : categories) {
            if (normalizeKey(category.name()).equals(key)) {
                return category;
            }
        }
        return null;
    }

    private static String normalizeKey(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }

    private boolean compatible(UUID id) {
        return categories.stream().filter(category -> category.id().equals(id))
                .anyMatch(category -> billType == null || category.scope().supports(billType));
    }

    private void activateItem(OptionItem item) {
        if (item == null) {
            return;
        }
        switch (item.kind()) {
            case CATEGORY -> choose(item.category());
            case CREATE -> {
                popup.setVisible(false);
                userTyping = false;
                if (createRequest != null) {
                    createRequest.accept(item.text());
                }
            }
            case DISABLED_CONFLICT -> {
                popup.setVisible(false);
                if (conflictHandler != null) {
                    conflictHandler.accept("已存在同名停用分类「" + item.text() + "」，请前往分类管理启用后再使用。");
                }
            }
        }
    }

    private void choose(Category category) {
        if (category == null) {
            return;
        }
        popup.setVisible(false);
        userTyping = false;
        if (selectionClearsAutomatically) {
            selectedId = null;
            suppressEvents = true;
            try {
                search.setText("");
            } finally {
                suppressEvents = false;
            }
            updateLeadingIcon(null);
            refreshModel("");
        } else {
            select(category.id());
        }
        if (selectionChanged != null) {
            selectionChanged.accept(category.id(), category.name());
        }
    }

    private void select(UUID id) {
        selectedId = id;
        syncSearchTextToSelected();
        refreshModel("");
    }

    private void syncSearchTextToSelected() {
        suppressEvents = true;
        try {
            Category selectedCat = selectedId == null ? null
                    : categories.stream().filter(c -> c.id().equals(selectedId)).findFirst().orElse(null);
            search.setText(selectedCat == null ? "" : selectedCat.name());
            updateLeadingIcon(selectedCat);
        } finally {
            suppressEvents = false;
        }
    }

    private void updateLeadingIcon(Category selectedCat) {
        if (selectedCat != null) {
            leadingIconLabel.setIcon(IconLoader.categoryBadgeIcon(
                    selectedCat.iconKey(), selectedCat.colorHex(), 22));
        } else {
            leadingIconLabel.setIcon(IconLoader.load("search", 15, UiTokens.TEXT_TERTIARY));
        }
    }

    private enum OptionKind { CATEGORY, CREATE, DISABLED_CONFLICT }

    private record OptionItem(OptionKind kind, Category category, String text) {
        static OptionItem ofCategory(Category category) {
            return new OptionItem(OptionKind.CATEGORY, category, category.name());
        }

        static OptionItem ofCreate(String name) {
            return new OptionItem(OptionKind.CREATE, null, name);
        }

        static OptionItem ofDisabledConflict(String name) {
            return new OptionItem(OptionKind.DISABLED_CONFLICT, null, name);
        }
    }

    private final class Renderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            OptionItem item = (OptionItem) value;
            label.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 12));
            label.setIconTextGap(8);
            if (item.kind() == OptionKind.CREATE) {
                label.setIcon(IconLoader.load("plus", 15, UiTokens.BRAND));
                label.setText("创建「" + item.text() + "」分类…");
                label.setFont(UiTokens.uiFont(13, Font.BOLD));
                label.setForeground(UiTokens.BRAND);
                label.setBackground(selected ? UiTokens.BRAND_SOFT : UiTokens.ELEVATED_BG);
                return label;
            }
            if (item.kind() == OptionKind.DISABLED_CONFLICT) {
                label.setIcon(IconLoader.load("alert", 15, UiTokens.WARNING));
                label.setText("已存在同名停用分类「" + item.text() + "」· 请前往管理页启用");
                label.setFont(UiTokens.uiFont(12, Font.PLAIN));
                label.setForeground(UiTokens.WARNING);
                label.setBackground(selected ? new java.awt.Color(0xFFF6E8) : UiTokens.ELEVATED_BG);
                return label;
            }
            Category category = item.category();
            int count = usageCounts.getOrDefault(category.id(), 0);
            boolean isCurrent = category.id().equals(selectedId);
            label.setIcon(IconLoader.categoryBadgeIcon(category.iconKey(), category.colorHex(), 22));
            label.setText(category.name() + (category.enabled() ? "" : "（停用）") + "    " + count + " 笔");
            label.setFont(UiTokens.uiFont(13, isCurrent ? Font.BOLD : Font.PLAIN));
            label.setForeground(isCurrent ? UiTokens.BRAND
                    : category.enabled() ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_TERTIARY);
            label.setBackground(selected || isCurrent ? UiTokens.BRAND_SOFT : UiTokens.ELEVATED_BG);
            return label;
        }
    }
}
