package org.jahia.modules.contentreports.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LogTextTest {

    @Test
    void writesAValueOnOneLine() {
        assertEquals("/sites/a_b_c_d", LogText.of("/sites/a\nb\rc\u2028d"));
        assertEquals("/sites/é à.csv", LogText.of("/sites/é à.csv"));
        assertEquals("null", LogText.of(null));
    }

    @Test
    void shortensALongValue() {
        assertEquals(LogText.MAX_LENGTH, LogText.of("a".repeat(5000)).length());
    }
}
