package com.starflow.ui.component;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.Timer;

import com.starflow.domain.model.Tag;
import com.starflow.ui.theme.UiTokens;

/** 多选标签输入器：显式删除、最多 10 个、250ms 输入回退。 */
public final class TagInput extends JPanel {
    public static final int MAX_TAGS = 10;
    private final JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
    private final JTextField input = new JTextField();
    private final Timer settle = new Timer(250, event -> refreshCandidates());
    private List<Tag> tags = List.of();
    private List<UUID> selectedIds = List.of();
    private Runnable changed = () -> { };

    public TagInput() {
        super(new BorderLayout(0, 6));
        setOpaque(false);
        chips.setOpaque(false);
        input.putClientProperty("JTextField.placeholderText", "输入标签…");
        input.addActionListener(event -> addTypedTag());
        input.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent event) { settle.restart(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent event) { settle.restart(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent event) { }
        });
        input.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent event) { settle.stop(); }
        });
        add(chips, BorderLayout.NORTH);
        add(input, BorderLayout.CENTER);
        setPreferredSize(new Dimension(300, 76));
    }

    public void setTags(List<Tag> tags) {
        this.tags = List.copyOf(tags);
        renderChips();
    }

    public void setSelectedIds(List<UUID> ids) {
        this.selectedIds = ids == null ? List.of() : List.copyOf(ids);
        renderChips();
    }

    public List<UUID> selectedIds() {
        return selectedIds;
    }

    public void setChanged(Runnable changed) {
        this.changed = changed;
    }

    public JTextField inputField() {
        return input;
    }

    private void addTypedTag() {
        String query = input.getText().strip().toLowerCase(Locale.ROOT);
        if (query.isEmpty() || selectedIds.size() >= MAX_TAGS) {
            return;
        }
        tags.stream().filter(tag -> tag.enabled())
                .filter(tag -> tag.name().toLowerCase(Locale.ROOT).equals(query))
                .findFirst().ifPresentOrElse(this::select, () -> refreshCandidates());
    }

    private void select(Tag tag) {
        if (selectedIds.size() >= MAX_TAGS || selectedIds.contains(tag.id())) {
            return;
        }
        List<UUID> next = new ArrayList<>(selectedIds);
        next.add(tag.id());
        selectedIds = List.copyOf(next);
        input.setText("");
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
            String name = tag == null ? "已删除标签" : tag.name();
            JButton chip = new JButton(name + " ×");
            chip.setFont(UiTokens.uiFont(12, java.awt.Font.PLAIN));
            chip.setFocusable(true);
            chip.addActionListener(event -> remove(id));
            chips.add(chip);
        }
        chips.revalidate();
        chips.repaint();
        input.putClientProperty("JTextField.placeholderText",
                selectedIds.isEmpty() ? "输入标签…" : selectedIds.size() >= MAX_TAGS ? "最多 10 个标签" : "添加标签…");
    }

    private void refreshCandidates() {
        // 候选列表由页面或后续 popup 复用；此处只做输入停稳与显式选择保护。
        settle.stop();
    }
}
