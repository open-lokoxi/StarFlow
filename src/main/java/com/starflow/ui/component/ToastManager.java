package com.starflow.ui.component;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Objects;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.starflow.ui.theme.UiTokens;

/** 页面顶部 3 秒轻提示；悬停暂停自动关闭。 */
public final class ToastManager {
    private JPopupMenu current;
    private Timer timer;

    public void show(Component owner, String message) {
        show(owner, message, UiTokens.TEXT_PRIMARY);
    }

    public void show(Component owner, String message, Color foreground) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Toast 必须在 EDT 显示。");
        }
        Objects.requireNonNull(owner, "owner");
        close();
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER), BorderFactory.createEmptyBorder(8, 14, 8, 14)));
        JLabel label = new JLabel(message);
        label.setForeground(foreground);
        popup.add(label);
        popup.pack();
        Point location = owner.getLocationOnScreen();
        popup.show(owner, Math.max(16, (owner.getWidth() - popup.getWidth()) / 2),
                Math.max(12, location.y + 48));
        popup.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) { if (timer != null) timer.stop(); }
            @Override public void mouseExited(MouseEvent event) { if (timer != null) timer.restart(); }
        });
        current = popup;
        timer = new Timer(3000, event -> close());
        timer.setRepeats(false);
        timer.start();
    }

    public void close() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        if (current != null) {
            current.setVisible(false);
            current = null;
        }
    }

    public boolean isVisible() {
        return current != null && current.isVisible();
    }
}
