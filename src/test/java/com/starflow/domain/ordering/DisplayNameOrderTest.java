package com.starflow.domain.ordering;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DisplayNameOrderTest {

    @Test
    void sortsChineseNamesAndUsesIdForStableTies() {
        UUID firstId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID secondId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        List<Named> values = new ArrayList<>(List.of(
                new Named(secondId, "购物"),
                new Named(firstId, "购物"),
                new Named(UUID.randomUUID(), "餐饮")));

        values.sort(DisplayNameOrder.comparator(Named::name, Named::id));

        assertEquals(List.of("餐饮", "购物", "购物"), values.stream().map(Named::name).toList());
        assertEquals(List.of(firstId, secondId), values.subList(1, 3).stream().map(Named::id).toList());
    }

    private record Named(UUID id, String name) {
    }
}
