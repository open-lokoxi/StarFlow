package com.starflow.ui.component;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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

import com.starflow.domain.enums.BillType;
import com.starflow.domain.model.Category;
import com.starflow.domain.ordering.DisplayNameOrder;
import com.starflow.ui.theme.UiTokens;

/** 分类单选搜索器；按使用频次降序，同次按中文名称。 */
public final class CategorySelector extends JPanel {
    private final JTextField search = new JTextField();
    private final JPopupMenu popup = new JPopupMenu();
    private final JList<Category> list = new JList<>();
    private final DefaultListModel<Category> model = new DefaultListModel<>();
    private List<Category> categories = List.of();
    private Map<UUID, Integer> usageCounts = Map.of();
    private BillType billType = BillType.EXPENSE;
    private UUID selectedId;
    private boolean createEnabled;
    private Consumer<String> createRequest;
    private BiConsumer<UUID, String> selectionChanged;
    private boolean suppressEvents;

    public CategorySelector() {
        super(new BorderLayout(4, 0));
        setOpaque(false);
        search.setFont(UiTokens.uiFont(13, Font.PLAIN));
        search.setPreferredSize(new Dimension(180, UiTokens.CONTROL_HEIGHT));
        search.putClientProperty("JTextField.placeholderText", "搜索或选择分类");
        search.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_DOWN) {
                    open();
                } else if (event.getKeyCode() == KeyEvent.VK_ENTER && list.isShowing()
                        && list.getSelectedValue() != null) {
                    choose(list.getSelectedValue());
                    event.consume();
                } else if (event.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    popup.setVisible(false);
                }
            }
        });
        search.addActionListener(event -> open());
        search.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { open(); }
        });

        JButton dropdown = new JButton(new javax.swing.Icon() {
            @Override
            public void paintIcon(Component c, java.awt.Graphics g0, int x, int y) {
                java.awt.Graphics2D g = (java.awt.Graphics2D) g0.create();
                try {
                    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(UiTokens.TEXT_SECONDARY);
                    g.setStroke(new java.awt.BasicStroke(1.5f, java.awt.BasicStroke.CAP_ROUND,
                            java.awt.BasicStroke.JOIN_ROUND));
                    g.drawLine(x + 2, y + 3, x + 6, y + 7);
                    g.drawLine(x + 6, y + 7, x + 10, y + 3);
                } finally {
                    g.dispose();
                }
            }

            @Override
            public int getIconWidth() {
                return 12;
            }

            @Override
            public int getIconHeight() {
                return 10;
            }
        });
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
                open();
            }
        });
        search.putClientProperty("JTextField.trailingComponent", dropdown);

        list.setModel(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Renderer());
        list.setFixedCellHeight(36);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 1) {
                    choose(list.getSelectedValue());
                }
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
        refreshModel();
    }

    public void setBillType(BillType type) {
        if (billType != type) {
            billType = Objects.requireNonNull(type, "type");
            if (!compatible(selectedId)) {
                select(null);
            }
            refreshModel();
        }
    }

    public void setSelected(UUID categoryId) {
        selectedId = categoryId;
        refreshModel();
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

    public void setSelectionChanged(BiConsumer<UUID, String> selectionChanged) {
        this.selectionChanged = selectionChanged;
    }

    public JTextField searchField() {
        return search;
    }

    public void open() {
        refreshModel();
        if (model.isEmpty()) {
            popup.setVisible(false);
            return;
        }
        int popupHeight = Math.min(240, model.size() * 36 + 6);
        list.setPreferredSize(new Dimension(Math.max(240, getWidth()), popupHeight));
        if (search.isShowing()) {
            popup.show(search, 0, search.getHeight() + 4);
            search.requestFocusInWindow();
        }
    }

    private void refreshModel() {
        if (suppressEvents) {
            return;
        }
        model.clear();
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        List<Category> candidates = new ArrayList<>(categories.stream()
                .filter(category -> category.enabled() || category.id().equals(selectedId))
                .filter(category -> category.scope().supports(billType))
                .filter(category -> query.isEmpty()
                        || category.name().toLowerCase(Locale.ROOT).contains(query))
                .toList());
        Comparator<Category> order = Comparator
                .comparingInt((Category category) -> usageCounts.getOrDefault(category.id(), 0)).reversed()
                .thenComparing(DisplayNameOrder.comparator(Category::name, Category::id));
        candidates.sort(order);
        candidates.forEach(model::addElement);
        if (selectedId != null) {
            search.setText(selectedName());
        }
        search.putClientProperty("JTextField.placeholderText",
                query.isEmpty() && (selectedId == null || selectedName().isEmpty()) ? "搜索或选择分类" : "");
    }

    private boolean compatible(UUID id) {
        return categories.stream().filter(category -> category.id().equals(id))
                .anyMatch(category -> category.scope().supports(billType));
    }

    private void choose(Category category) {
        if (category == null) {
            return;
        }
        popup.setVisible(false);
        select(category.id());
        if (selectionChanged != null) {
            selectionChanged.accept(category.id(), category.name());
        }
    }

    private void select(UUID id) {
        suppressEvents = true;
        try {
            selectedId = id;
            search.setText(id == null ? "" : selectedName());
        } finally {
            suppressEvents = false;
        }
        refreshModel();
    }

    private final class Renderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            Category category = (Category) value;
            int count = usageCounts.getOrDefault(category.id(), 0);
            boolean isCurrent = category.id().equals(selectedId);
            label.setText(category.name() + (category.enabled() ? "" : "（停用）") + "    " + count + " 笔");
            label.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
            label.setFont(UiTokens.uiFont(13, isCurrent ? Font.BOLD : Font.PLAIN));
            label.setForeground(isCurrent ? UiTokens.BRAND
                    : category.enabled() ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_TERTIARY);
            label.setBackground(selected || isCurrent ? UiTokens.BRAND_SOFT : UiTokens.ELEVATED_BG);
            return label;
        }
    }
}
