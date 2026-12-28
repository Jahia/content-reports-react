package org.jahia.modules.contentreports.accessreview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A wrong value in the configuration file gives the default limit.
 */
class AccessReviewSettingsTest {

    private final AccessReviewSettings settings = new AccessReviewSettings();

    @Test
    void hasDefaultLimits() {
        settings.configure(Collections.emptyMap());

        assertEquals(90, settings.getUnusedAfterDays());
        assertEquals(365, settings.getTokenMaxAgeDays());
        assertEquals(24, settings.getLoginHistoryMonths());
    }

    @Test
    void readsTheLimits() {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("unusedAfterDays", " 30 ");
        properties.put("tokenMaxAgeDays", "180");
        properties.put("loginHistoryMonths", "12");
        settings.configure(properties);

        assertEquals(30, settings.getUnusedAfterDays());
        assertEquals(180, settings.getTokenMaxAgeDays());
        assertEquals(12, settings.getLoginHistoryMonths());
    }

    @Test
    void ignoresAWrongNumberOfMonths() {
        settings.configure(Collections.singletonMap("loginHistoryMonths", "1201"));

        assertEquals(24, settings.getLoginHistoryMonths());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "ninety", "36501", "99999999999"})
    void ignoresAWrongLimit(String value) {
        settings.configure(Collections.singletonMap("unusedAfterDays", value));

        assertEquals(90, settings.getUnusedAfterDays());
    }
}
