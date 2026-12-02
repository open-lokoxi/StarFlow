package com.starflow.ui.entry;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JCheckBox;
import javax.swing.JTextArea;
import javax.swing.JTextField;

public final class EntryViewTestSupport {
    private EntryViewTestSupport() {
    }

    private static final List<String> FIELD_ROLES =
            List.of("entry.amount", "entry.date", "entry.time", "entry.purpose");

    public static void setValidDraft(EntryView entryView) {
        setAmount(entryView, "12.30");
        textField(entryView, 1).setText("2026-11-19");
        textField(entryView, 3).setText("校园午餐");
    }

    public static void setAmount(EntryView entryView, String amount) {
        textField(entryView, 0).setText(amount);
    }

    public static JTextField textField(EntryView entryView, int index) {
        return namedTextField(entryView, FIELD_ROLES.get(index));
    }

    private static JTextField namedTextField(EntryView entryView, String name) {
        for (JTextField field : textFields(entryView)) {
            if (name.equals(field.getName())) {
                return field;
            }
        }
        throw new IllegalStateException("Named text field not found: " + name);
    }

    public static JTextArea textArea(EntryView entryView) {
        return find(entryView, JTextArea.class);
    }

    public static JCheckBox checkBox(EntryView entryView, String text) {
        List<JCheckBox> checkBoxes = new ArrayList<>();
        collectCheckBoxes(entryView, checkBoxes);
        for (JCheckBox checkBox : checkBoxes) {
            if (text.equals(checkBox.getText())) {
                return checkBox;
            }
        }
        throw new IllegalStateException("CheckBox not found: " + text);
    }

    public static AbstractButton button(EntryView entryView, int index) {
        List<AbstractButton> buttons = new ArrayList<>();
        collectButtons(entryView, buttons);
        if (index < 0 || index >= buttons.size()) {
            throw new IllegalStateException("Button not found: " + index);
        }
        return buttons.get(index);
    }

    public static AbstractButton saveButton(EntryView entryView) {
        List<AbstractButton> buttons = new ArrayList<>();
        collectButtons(entryView, buttons);
        for (AbstractButton button : buttons) {
            if ("保存账单".equals(button.getText())) {
                return button;
            }
        }
        throw new IllegalStateException("Save button not found");
    }

    public static AbstractButton button(EntryView entryView, String text) {
        List<AbstractButton> buttons = new ArrayList<>();
        collectButtons(entryView, buttons);
        for (AbstractButton button : buttons) {
            if (text.equals(button.getText())) {
                return button;
            }
        }
        throw new IllegalStateException("Button not found: " + text);
    }

    public static List<String> comboOptionLabels(EntryView entryView, String itemTypeSimpleName) {
        List<JComboBox<?>> combos = new ArrayList<>();
        collectComboBoxes(entryView, combos);
        for (JComboBox<?> combo : combos) {
            if (combo.getItemCount() == 0
                    || !itemTypeSimpleName.equals(combo.getItemAt(0).getClass().getSimpleName())) {
                continue;
            }
            List<String> labels = new ArrayList<>();
            for (int index = 0; index < combo.getItemCount(); index++) {
                labels.add(String.valueOf(combo.getItemAt(index)));
            }
            return labels;
        }
        throw new IllegalStateException("ComboBox not found: " + itemTypeSimpleName);
    }

    private static List<JTextField> textFields(EntryView entryView) {
        List<JTextField> fields = new ArrayList<>();
        collectTextFields(entryView, fields);
        if (fields.size() < 4) {
            throw new IllegalStateException("Unexpected field count: " + fields.size());
        }
        return fields;
    }

    private static void collectTextFields(Container container, List<JTextField> fields) {
        for (Component component : container.getComponents()) {
            if (component instanceof JTextField field) {
                fields.add(field);
            }
            if (component instanceof Container child) {
                collectTextFields(child, fields);
            }
        }
    }

    private static void collectButtons(Container container, List<AbstractButton> buttons) {
        for (Component component : container.getComponents()) {
            if (component instanceof AbstractButton button) {
                buttons.add(button);
            }
            if (component instanceof Container child) {
                collectButtons(child, buttons);
            }
        }
    }

    private static void collectCheckBoxes(Container container, List<JCheckBox> checkBoxes) {
        for (Component component : container.getComponents()) {
            if (component instanceof JCheckBox checkBox) {
                checkBoxes.add(checkBox);
            }
            if (component instanceof Container child) {
                collectCheckBoxes(child, checkBoxes);
            }
        }
    }

    private static void collectComboBoxes(Container container, List<JComboBox<?>> combos) {
        for (Component component : container.getComponents()) {
            if (component instanceof JComboBox<?> combo) {
                combos.add(combo);
            }
            if (component instanceof Container child) {
                collectComboBoxes(child, combos);
            }
        }
    }

    private static <T> T find(Container container, Class<T> type) {
        for (Component component : container.getComponents()) {
            if (type.isInstance(component)) {
                return type.cast(component);
            }
            if (component instanceof Container child) {
                try {
                    return find(child, type);
                } catch (IllegalStateException exception) {
                    continue;
                }
            }
        }
        throw new IllegalStateException(type.getSimpleName() + " not found");
    }
}
