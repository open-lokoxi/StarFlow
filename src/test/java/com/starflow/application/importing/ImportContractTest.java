package com.starflow.application.importing;

import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportContractTest {
    @Test
    void mappingRequiresDateAmountAndType() {
        assertFalse(new ImportColumnMapping("", "金额", "类型", null, null, null, null, null)
                .hasAllRequiredColumns());
        assertTrue(new ImportColumnMapping("日期", "金额", "类型", null, null, null, null, null)
                .hasAllRequiredColumns());
    }
}
