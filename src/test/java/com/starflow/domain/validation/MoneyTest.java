package com.starflow.domain.validation;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MoneyTest {
    @ParameterizedTest
    @CsvSource({"0.01,1", "12,1200", "12.3,1230", "12.30,1230", "90000000000.00,9000000000000"})
    void convertsYuanToCentExactly(String input, long expectedCent) {
        assertEquals(expectedCent, Money.parseCent(input));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "0.00", "-1", "+1", "1e2", "NaN", "Infinity", "1.001",
            "1.", ".5", " 1", "1 ", "1,000", "１２", "90000000000.01", "999999999999999999999999"})
    void rejectsInvalidOrOutOfRangeAmount(String input) {
        assertThrows(IllegalArgumentException.class, () -> Money.parseCent(input));
    }

    @ParameterizedTest
    @CsvSource({"1,0.01", "1200,12.00", "-1200,-12.00", "0,0.00", "9223372036854775807,92233720368547758.07"})
    void formatsAmountsAndSummaryBalancesWithTwoDecimals(long amountCent, String expected) {
        assertEquals(expected, Money.formatCent(amountCent));
    }
}
