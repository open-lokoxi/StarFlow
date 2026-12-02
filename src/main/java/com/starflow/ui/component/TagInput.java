package com.starflow.ui.component;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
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

import com.starflow.domain.model.Tag;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.ui.theme.IconLoader;
import com.starflow.ui.theme.UiTokens;

/**
 * 多选标签输入器：显式删除、退格删末项、最多 10 个、250ms 输入回退、
 * 下拉搜索候选、动态创建入口与同名/停用项冲突拦截。
 */
public final class TagInput extends JPanel {
    public static final int MAX_TAGS = 10;
    private final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
    private final JTextField input = new JTextField();
    private final JPopupMenu popup = new JPopupMenu();
    private final DefaultListModel<TagOption> model = new DefaultListModel<>();
    private final JList<TagOption> list = new JList<>(model);
    private final Timer settle = new Timer(250, event -> refreshCandidatesAndPopup());
    private List<Tag> tags = List.of();
    private List<UUID> selectedIds = List.of();
    private boolean createEnabled;
    private Consumer<String> createRequest;
    private Consumer<String> conflictHandler;
    private Runnable changed = () -> { };
    private boolean suppressEvents;
    private boolean chipsVisible = true;
    private String placeholderText = "输入标签…";
    private boolean focusBorderEnabled;

    public TagInput() {
        super(new BorderLayout(0, 4));
        setOpaque(false);
        setBackground(UiTokens.ELEVATED_BG);
        setBorder(BorderFactory.createEmptyBorder(0, 1, 0, 1));
        settle.setRepeats(false);
        chips.setOpaque(false);
        chips.setVisible(false);
        input.setFont(UiTokens.uiFont(13, Font.PLAIN));
        input.setPreferredSize(new Dimension(180, UiTokens.CONTROL_HEIGHT));
        input.putClientProperty("JTextField.placeholderText", placeholderText);

        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_BACK_SPACE
                        && input.getText().isEmpty() && !selectedIds.isEmpty()) {
                    remove(selectedIds.get(selectedIds.size() - 1));
                    event.consume();
                } else if (event.getKeyCode() == KeyEvent.VK_DOWN) {
                    if (!popup.isVisible()) {
                        refreshCandidatesAndPopup();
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
                } else if (event.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    popup.setVisible(false);
                }
            }
        });
        input.addActionListener(event -> handleEnter());
        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { onInputEdited(); }
            @Override public void removeUpdate(DocumentEvent event) { onInputEdited(); }
            @Override public void changedUpdate(DocumentEvent event) { }
        });
        input.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { refreshCandidatesAndPopup(); }
            @Override public void focusLost(FocusEvent event) { settle.stop(); }
        });

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Renderer());
        list.setFixedCellHeight(34);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent event) {
                activateClickedOption(event);
            }

            @Override public void mouseReleased(java.awt.event.MouseEvent event) {
                activateClickedOption(event);
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        popup.setBorder(BorderFactory.createLineBorder(UiTokens.BORDER_STRONG));
        popup.add(scroll);
        popup.setFocusable(false);

        add(chips, BorderLayout.NORTH);
        add(input, BorderLayout.CENTER);
    }

    /** 筛选栏等紧凑场景可关闭顶部 chips；默认 true，保持记一笔与编辑弹窗原表现。 */
    public void setChipsVisible(boolean visible) {
        chipsVisible = visible;
        renderChips();
    }

    public boolean chipsVisible() {
        return chipsVisible;
    }

    /** 筛选栏使用紧凑输入外壳；默认关闭，保持表单内原有容器风格。 */
    public void setFocusBorderEnabled(boolean enabled) {
        focusBorderEnabled = enabled;
        setBorder(BorderFactory.createEmptyBorder(0, 1, 0, 1));
        input.putClientProperty("FlatLaf.style", enabled
                ? "background: #FFFFFF; borderColor: #D1D1D6; focusedBorderColor: #0071E3; focusWidth: 0"
                : null);
        input.setBorder(enabled
                ? BorderFactory.createEmptyBorder(0, 11, 0, 9)
                : javax.swing.UIManager.getBorder("TextField.border"));
        input.setOpaque(enabled);
        input.setBackground(UiTokens.ELEVATED_BG);
        input.revalidate();
        repaint();
    }
    /** 自定义占位词，不影响默认表单输入器。 */
    public void setPlaceholderText(String text) {
        placeholderText = text == null || text.isBlank() ? "输入标签…" : text;
        updatePlaceholder();
    }

    public void setTags(List<Tag> tags) {
        this.tags = List.copyOf(tags);
        renderChips();
        rebuildModel(input.getText());
    }

    public void setSelectedIds(List<UUID> ids) {
        this.selectedIds = ids == null ? List.of() : List.copyOf(ids);
        renderChips();
        rebuildModel(input.getText());
    }

    public List<UUID> selectedIds() {
        return selectedIds;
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

    public void setChanged(Runnable changed) {
        this.changed = changed;
    }

    public JTextField inputField() {
        return input;
    }

    public void clearInput() {
        suppressEvents = true;
        try {
            input.setText("");
        } finally {
            suppressEvents = false;
        }
        updatePlaceholder();
        popup.setVisible(false);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        input.setEnabled(enabled);
        if (!enabled) {
            popup.setVisible(false);
        }
    }

    public void simulateSearchForTest(String query) {
        suppressEvents = true;
        try {
            input.setText(query == null ? "" : query);
        } finally {
            suppressEvents = false;
        }
        rebuildModel(query);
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
            TagOption option = model.getElementAt(i);
            if (option.kind() == OptionKind.CREATE || option.kind() == OptionKind.DISABLED_CONFLICT) {
                activateOption(option);
                return;
            }
        }
    }

    public void selectFirstCandidateForTest() {
        for (int i = 0; i < model.size(); i++) {
            TagOption option = model.getElementAt(i);
            if (option.kind() == OptionKind.TAG) {
                activateOption(option);
                return;
            }
        }
    }

    private void onInputEdited() {
        if (suppressEvents) {
            return;
        }
        settle.restart();
    }

    private void handleEnter() {
        if (popup.isVisible() && list.getSelectedValue() != null) {
            activateOption(list.getSelectedValue());
            return;
        }
        String trimmed = input.getText().strip();
        if (trimmed.isEmpty() || selectedIds.size() >= MAX_TAGS) {
            return;
        }
        Tag exact = findExactMatch(trimmed);
        if (exact != null) {
            if (exact.enabled()) {
                select(exact);
            } else if (conflictHandler != null) {
                conflictHandler.accept("已存在同名停用标签「" + exact.name() + "」，请前往标签管理启用。");
            }
            return;
        }
        if (createEnabled && createRequest != null) {
            createRequest.accept(trimmed);
        }
    }

    private void refreshCandidatesAndPopup() {
        settle.stop();
        rebuildModel(input.getText());
        if (!model.isEmpty() && selectedIds.size() < MAX_TAGS) {
            showPopup();
        } else {
            popup.setVisible(false);
        }
    }

    private void showPopup() {
        int popupHeight = Math.min(210, model.size() * 34 + 8);
        list.setPreferredSize(new Dimension(Math.max(220, getWidth()), popupHeight));
        if (!input.isShowing()) {
            return;
        }
        popup.show(input, 0, input.getHeight() + 4);
        input.requestFocusInWindow();
    }

    private void rebuildModel(String rawQuery) {
        model.clear();
        String trimmed = rawQuery == null ? "" : rawQuery.strip();
        String key = normalizeKey(trimmed);
        List<Tag> candidates = new ArrayList<>(tags.stream()
                .filter(Tag::enabled)
                .filter(tag -> !selectedIds.contains(tag.id()))
                .filter(tag -> key.isEmpty() || normalizeKey(tag.name()).contains(key))
                .toList());
        candidates.sort(DisplayNameOrder.comparator(Tag::name, Tag::id));
        for (Tag tag : candidates) {
            model.addElement(TagOption.ofTag(tag));
        }
        if (createEnabled && !trimmed.isEmpty() && selectedIds.size() < MAX_TAGS) {
            Tag exact = findExactMatch(trimmed);
            if (exact == null) {
                model.addElement(TagOption.ofCreate(trimmed));
            } else if (!exact.enabled()) {
                model.addElement(TagOption.ofDisabledConflict(exact.name()));
            }
        }
        if (!model.isEmpty()) {
            list.setSelectedIndex(0);
        }
    }

    private void activateClickedOption(java.awt.event.MouseEvent event) {
        int index = list.locationToIndex(event.getPoint());
        if (index < 0 || index >= model.size()) {
            return;
        }
        java.awt.Rectangle bounds = list.getCellBounds(index, index);
        if (bounds == null || !bounds.contains(event.getPoint())) {
            return;
        }
        activateOption(model.getElementAt(index));
    }

    private Tag findExactMatch(String name) {
        String key = normalizeKey(name);
        for (Tag tag : tags) {
            if (normalizeKey(tag.name()).equals(key)) {
                return tag;
            }
        }
        return null;
    }

    private static String normalizeKey(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }

    private void activateOption(TagOption option) {
        if (option == null) {
            return;
        }
        switch (option.kind()) {
            case TAG -> {
                popup.setVisible(false);
                select(option.tag());
            }
            case CREATE -> {
                popup.setVisible(false);
                if (createRequest != null) {
                    createRequest.accept(option.text());
                }
            }
            case DISABLED_CONFLICT -> {
                popup.setVisible(false);
                if (conflictHandler != null) {
                    conflictHandler.accept("已存在同名停用标签「" + option.text() + "」，请前往标签管理启用。");
                }
            }
        }
    }

    private void select(Tag tag) {
        if (selectedIds.size() >= MAX_TAGS || selectedIds.contains(tag.id())) {
            return;
        }
        List<UUID> next = new ArrayList<>(selectedIds);
        next.add(tag.id());
        selectedIds = List.copyOf(next);
        clearInput();
        renderChips();
        changed.run();
    }

    private void remove(UUID id) {
        List<UUID> next = new ArrayList<>(selectedIds);
        next.remove(id);
        selectedIds = List.copyOf(next);
        renderChips();
        changed.run();
    }

    private void renderChips() {
        chips.removeAll();
        Set<UUID> seen = new LinkedHashSet<>(selectedIds);
        for (UUID id : seen) {
            Tag tag = tags.stream().filter(value -> value.id().equals(id)).findFirst().orElse(null);
            String name = tag == null ? "已删除标签"
                    : tag.enabled() ? tag.name() : tag.name() + "（停用）";
            Color tagColor = tag != null ? IconLoader.parseHexColor(tag.colorHex(), UiTokens.BRAND)
                    : UiTokens.TEXT_TERTIARY;
            Color fill = tag != null && !tag.enabled()
                    ? new Color(0xFFF6E8)
                    : new Color(tagColor.getRed(), tagColor.getGreen(), tagColor.getBlue(), 26);
            Color border = tag != null && !tag.enabled()
                    ? new Color(0xF3D4A0)
                    : new Color(tagColor.getRed(), tagColor.getGreen(), tagColor.getBlue(), 92);
            JButton chip = new JButton(name + " ×", IconLoader.colorDotIcon(
                    tag != null ? tag.colorHex() : "#86868B", 8)) {
                @Override
                protected void paintComponent(java.awt.Graphics g0) {
                    java.awt.Graphics2D g = (java.awt.Graphics2D) g0.create();
                    try {
                        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                        int arc = getHeight();
                        g.setColor(getModel().isRollover() ? new Color(0xFFE5E3) : fill);
                        g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                        g.setColor(getModel().isRollover() ? new Color(0xF3C3BE) : border);
                        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                    } finally {
                        g.dispose();
                    }
                    super.paintComponent(g0);
                }
            };
            chip.setIconTextGap(5);
            chip.setFont(UiTokens.uiFont(12, Font.PLAIN));
            chip.setForeground(tag != null && !tag.enabled() ? UiTokens.WARNING : UiTokens.TEXT_PRIMARY);
            chip.setContentAreaFilled(false);
            chip.setOpaque(false);
            chip.setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
            chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            chip.setFocusPainted(false);
            chip.setFocusable(true);
            chip.addActionListener(event -> remove(id));
            chips.add(chip);
        }
        chips.setVisible(chipsVisible && !seen.isEmpty());
        chips.revalidate();
        chips.repaint();
        updatePlaceholder();
    }

    private void updatePlaceholder() {
        String text = selectedIds.size() >= MAX_TAGS ? "最多 10 个标签"
                : selectedIds.isEmpty() ? placeholderText : "添加标签…";
        input.putClientProperty("JTextField.placeholderText", text);
    }

    private enum OptionKind { TAG, CREATE, DISABLED_CONFLICT }

    private record TagOption(OptionKind kind, Tag tag, String text) {
        static TagOption ofTag(Tag tag) {
            return new TagOption(OptionKind.TAG, tag, tag.name());
        }

        static TagOption ofCreate(String name) {
            return new TagOption(OptionKind.CREATE, null, name);
        }

        static TagOption ofDisabledConflict(String name) {
            return new TagOption(OptionKind.DISABLED_CONFLICT, null, name);
        }
    }

    private final class Renderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            TagOption option = (TagOption) value;
            label.setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 12));
            label.setIconTextGap(8);
            if (option.kind() == OptionKind.CREATE) {
                label.setIcon(IconLoader.load("plus", 14, UiTokens.BRAND));
                label.setText("创建「" + option.text() + "」标签…");
                label.setFont(UiTokens.uiFont(13, Font.BOLD));
                label.setForeground(UiTokens.BRAND);
                label.setBackground(selected ? UiTokens.BRAND_SOFT : UiTokens.ELEVATED_BG);
                return label;
            }
            if (option.kind() == OptionKind.DISABLED_CONFLICT) {
                label.setIcon(IconLoader.load("alert", 14, UiTokens.WARNING));
                label.setText("已存在同名停用标签「" + option.text() + "」· 请前往管理页启用");
                label.setFont(UiTokens.uiFont(12, Font.PLAIN));
                label.setForeground(UiTokens.WARNING);
                label.setBackground(selected ? new Color(0xFFF6E8) : UiTokens.ELEVATED_BG);
                return label;
            }
            label.setIcon(IconLoader.colorDotIcon(option.tag().colorHex(), 9));
            label.setText(option.tag().name());
            label.setFont(UiTokens.uiFont(13, Font.PLAIN));
            label.setForeground(UiTokens.TEXT_PRIMARY);
            label.setBackground(selected ? UiTokens.BRAND_SOFT : UiTokens.ELEVATED_BG);
            return label;
        }
    }
}
