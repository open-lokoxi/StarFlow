package com.starflow.domain.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.starflow.domain.DomainValidationException;

class AmountShareTest {

    @Test
    void ratioComputesExactFractionAsDouble() {
        assertEquals(0.2, new AmountShare(1000, 5000).ratio(), 1e-9);
        assertEquals(0.05, new AmountShare(10000, 200000).ratio(), 1e-9);
        assertEquals(1.0, new AmountShare(1000, 1000).ratio(), 1e-9);
    }

    @Test
    void zeroDenominatorReturnsZeroWithoutNanOrInfinity() {
        AmountShare share = new AmountShare(100, 0);

        assertEquals(0.0, share.ratio());
        assertFalse(Double.isNaN(share.ratio()));
        assertFalse(Double.isInfinite(share.ratio()));
        assertTrue(share.hasZeroDenominator());
    }

    @Test
    void zeroFactoryHasZeroRatio() {
        AmountShare share = AmountShare.zero();

        assertEquals(0, share.numeratorCent());
        assertEquals(0, share.denominatorCent());
        assertEquals(0.0, share.ratio());
        assertTrue(share.hasZeroDenominator());
    }

    @Test
    void domainLayerDoesNotClampRatioAboveOne() {
        assertEquals(2.0, new AmountShare(2000, 1000).ratio(), 1e-9);
    }

    @Test
    void rejectsNegativeAmounts() {
        assertThrows(DomainValidationException.class, () -> new AmountShare(-1, 100));
        assertThrows(DomainValidationException.class, () -> new AmountShare(100, -1));
    }
}
