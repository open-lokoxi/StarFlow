package com.starflow.ui.component;

import java.awt.Component;
import java.awt.Container;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import com.starflow.application.query.BillView;
import com.starflow.application.statistics.EntryOverviewView;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.statistics.AmountSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntryOverviewPanelTest {
    @Test
    void rendersSummaryTrendAndRecentRows() throws Exception {
        EntryOverviewPanel panel = new EntryOverviewPanel();
        BillView bill = new BillView(UUID.randomUUID(), LocalDateTime.of(2026, 11, 2, 9, 0),
                TimePrecision.SECOND, LocalDateTime.of(2026, 11, 2, 10, 0), BillType.EXPENSE,
                1200, "午餐", UUID.randomUUID(), "餐饮", "utensils", "#D15B52", true,
                List.of(), List.of(), PaymentMethod.WECHAT, "", BillSource.MANUAL, null);
        SwingUtilities.invokeAndWait(() -> panel.render(new EntryOverviewView(1, 2026, 11,
                AmountSummary.of(5000, 1200),
                List.of(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 1200L, 0L), List.of(bill))));
        assertTrue(findText(panel, "11 月概览"));
        assertTrue(findText(panel, "午餐"));
        assertTrue(findText(panel, "¥12.00"));
        SwingUtilities.invokeAndWait(() -> panel.applyExpandedForTest(bill.id()));
        assertEquals(bill.id(), panel.expandedBillId());
    }

    private static boolean findText(Container container, String text) {
        for (Component component : container.getComponents()) {
            if (component instanceof JLabel label && label.getText() != null
                    && label.getText().contains(text)) {
                return true;
            }
            if (component instanceof AbstractButton button && button.getText() != null
                    && button.getText().contains(text)) {
                return true;
            }
            if (component instanceof Container child && findText(child, text)) {
                return true;
            }
        }
        return false;
    }
}
