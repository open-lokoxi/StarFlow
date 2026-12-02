package com.starflow.ui.theme;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class IconLoaderTest {
    @Test
    void loadsOnlyKnownResourceKeys() {
        assertNotNull(IconLoader.load("plus", 18, 18));
        assertNull(IconLoader.load("../../etc/passwd", 18, 18));
        assertNull(IconLoader.load("missing-icon", 18, 18));
    }
}
