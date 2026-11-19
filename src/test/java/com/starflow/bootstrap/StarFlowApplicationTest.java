package com.starflow.bootstrap;

import org.junit.jupiter.api.Test;

import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class StarFlowApplicationTest {
    @Test
    void startsWithInjectedClockDefaultDataAndZeroRevision() {
        AppContext context = StarFlowApplication.start(DomainFixtures.CLOCK);
        assertSame(DomainFixtures.CLOCK, context.clock());
        assertEquals(0, context.snapshot().revision());
        assertEquals(9, context.snapshot().categoriesById().size());
        assertEquals(DomainFixtures.NOW.toLocalDate(), context.snapshot().data().settings().lastSelectedDate());
    }
}
