package com.starflow.domain.model;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.ImportFileType;
import com.starflow.domain.enums.ImportStatus;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImportBatchTest {
    @Test
    void acceptsConsistentSuccessAndPartialCounts() {
        assertDoesNotThrow(() -> new ImportBatch(DomainFixtures.batch().id(), BillSource.ALIPAY,
                "demo.csv", ImportFileType.CSV, DomainFixtures.NOW, 1, 1, 0, 0, 0,
                ImportStatus.SUCCESS));
        assertDoesNotThrow(() -> new ImportBatch(DomainFixtures.batch().id(), BillSource.WECHAT,
                "demo.csv", ImportFileType.CSV, DomainFixtures.NOW, 100, 80, 10, 5, 15,
                ImportStatus.PARTIAL));
    }

    @Test
    void rejectsAcceptedRowsGreaterThanTotalRows() {
        assertThrows(DomainValidationException.class, () -> new ImportBatch(DomainFixtures.batch().id(),
                BillSource.ALIPAY, "demo.csv", ImportFileType.CSV, DomainFixtures.NOW,
                2, 3, 0, 0, 0, ImportStatus.PARTIAL));
    }
    @Test
    void rejectsInvalidCountsDuplicateSubsetStatusAndManualPlatform() {
        assertThrows(DomainValidationException.class, () -> new ImportBatch(DomainFixtures.batch().id(),
                BillSource.ALIPAY, "demo.csv", ImportFileType.CSV, DomainFixtures.NOW,
                10, 3, 0, 0, 0, ImportStatus.PARTIAL));
        assertThrows(DomainValidationException.class, () -> new ImportBatch(DomainFixtures.batch().id(),
                BillSource.ALIPAY, "demo.csv", ImportFileType.CSV, DomainFixtures.NOW,
                10, 3, 0, 0, 7, ImportStatus.SUCCESS));
        assertThrows(DomainValidationException.class, () -> new ImportBatch(DomainFixtures.batch().id(),
                BillSource.ALIPAY, "demo.csv", ImportFileType.CSV, DomainFixtures.NOW,
                10, 0, 0, 0, 10, ImportStatus.PARTIAL));
        assertThrows(DomainValidationException.class, () -> new ImportBatch(DomainFixtures.batch().id(),
                BillSource.MANUAL, "demo.csv", ImportFileType.CSV, DomainFixtures.NOW,
                1, 1, 0, 0, 0, ImportStatus.SUCCESS));
    }
    @Test
    void rejectsPathFreeFileNameViolations() {
        assertThrows(DomainValidationException.class, () -> new ImportBatch(DomainFixtures.batch().id(),
                BillSource.ALIPAY, "folder/demo.csv", ImportFileType.CSV, DomainFixtures.NOW,
                1, 1, 0, 0, 0, ImportStatus.SUCCESS));
        assertThrows(DomainValidationException.class, () -> new ImportBatch(DomainFixtures.batch().id(),
                BillSource.ALIPAY, "folder\\demo.csv", ImportFileType.CSV, DomainFixtures.NOW,
                1, 1, 0, 0, 0, ImportStatus.SUCCESS));
    }
}
