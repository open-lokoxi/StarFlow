package com.starflow.ui.metadata;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.Objects;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.starflow.application.metadata.DisabledReferenceReport;
import com.starflow.application.metadata.MetadataUsageService;

/** 页面顶部失效引用提醒；关闭只影响本次运行期。 */
public final class DisabledReferenceBanner extends JPanel {
    private final MetadataUsageService usageService;
    private final JLabel summary = new JLabel();
    private final JButton cleanupButton = new JButton("查看并清理");
    private final JButton dismissButton = new JButton("本次关闭");
    private DisabledReferenceReport report = emptyReport();
    private boolean dismissed;
    private Consumer<DisabledReferenceReport> openCleanup = ignored -> { };

    public DisabledReferenceBanner(MetadataUsageService usageService) {
        super(new BorderLayout(8, 0));
        this.usageService = usageService;
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(196, 145, 65)),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        setBackground(new Color(255, 246, 222));
        summary.setForeground(new Color(116, 77, 18));
        add(summary, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        actions.add(cleanupButton);
        actions.add(dismissButton);
        add(actions, BorderLayout.EAST);
        cleanupButton.addActionListener(event -> openCleanup.accept(report));
        dismissButton.addActionListener(event -> {
            dismissed = true;
            refresh();
        });
        setVisible(false);
    }

    public void setOpenCleanupAction(Consumer<DisabledReferenceReport> action) {
        openCleanup = Objects.requireNonNull(action, "action");
    }

    public DisabledReferenceReport report() {
        return report;
    }

    public void refresh() {
        requireEventDispatchThread();
        if (usageService == null) {
            report = emptyReport();
            setVisible(false);
            return;
        }
        try {
            report = usageService.disabledReferenceReport();
            if (report == null) {
                report = emptyReport();
            }
        } catch (RuntimeException exception) {
            report = emptyReport();
            summary.setText("失效引用检查失败；请稍后重试。");
            setVisible(!dismissed);
            revalidate();
            return;
        }
        if (report.isEmpty()) {
            setVisible(false);
            return;
        }
        summary.setText("失效引用：受影响账单 " + report.affectedBillCount()
                + " 笔，停用分类 " + report.disabledCategoryCount()
                + " 个，停用标签 " + report.disabledTagCount() + " 个。");
        setVisible(!dismissed);
        revalidate();
        repaint();
    }

    private static DisabledReferenceReport emptyReport() {
        return new DisabledReferenceReport(java.util.List.of(), java.util.Set.of(), java.util.Set.of());
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("失效引用提醒必须在 EDT 上刷新。");
        }
    }
}
