package org.jahia.modules.contentreports.accessreview;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Modified;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * The limits that the access review uses when a request gives none.
 */
@Component(service = AccessReviewSettings.class, immediate = true, configurationPid = "org.jahia.modules.contentreports.accessreview")
public class AccessReviewSettings {

    public static final int MAX_DAYS = 36_500;

    private static final int MAX_MONTHS = 1_200;
    private static final Logger LOGGER = LoggerFactory.getLogger(AccessReviewSettings.class);
    private static final int DEFAULT_UNUSED_AFTER_DAYS = 90;
    private static final int DEFAULT_LOGIN_HISTORY_MONTHS = 24;
    private static final int DEFAULT_TOKEN_MAX_AGE_DAYS = 365;

    private volatile int unusedAfterDays = DEFAULT_UNUSED_AFTER_DAYS;
    private volatile int tokenMaxAgeDays = DEFAULT_TOKEN_MAX_AGE_DAYS;

    private volatile int loginHistoryMonths = DEFAULT_LOGIN_HISTORY_MONTHS;

    @Activate
    @Modified
    public void configure(Map<String, Object> properties) {
        unusedAfterDays = days(properties, "unusedAfterDays", DEFAULT_UNUSED_AFTER_DAYS);
        loginHistoryMonths = number(properties, "loginHistoryMonths", DEFAULT_LOGIN_HISTORY_MONTHS, MAX_MONTHS);
        tokenMaxAgeDays = days(properties, "tokenMaxAgeDays", DEFAULT_TOKEN_MAX_AGE_DAYS);
    }

    /**
     * @return the number of days without login after which an account is unused
     */
    public int getUnusedAfterDays() {
        return unusedAfterDays;
    }

    /**
     * @return the age in days after which an API token is old
     */
    public int getTokenMaxAgeDays() {
        return tokenMaxAgeDays;
    }

    /**
     * @return the number of calendar months after which the last login of a user is deleted
     */
    public int getLoginHistoryMonths() {
        return loginHistoryMonths;
    }

    public static boolean isValidDays(int days) {
        return days >= 1 && days <= MAX_DAYS;
    }

    private static int days(Map<String, Object> properties, String name, int defaultDays) {
        return number(properties, name, defaultDays, MAX_DAYS);
    }

    private static int number(Map<String, Object> properties, String name, int defaultNumber, int max) {
        final Object value = properties.get(name);
        if (value == null) {
            return defaultNumber;
        }
        try {
            final int number = Integer.parseInt(value.toString().trim());
            if (number >= 1 && number <= max) {
                return number;
            }
        } catch (NumberFormatException e) {
            LOGGER.debug("Not a number", e);
        }
        LOGGER.warn("Access review: the setting {} must be a whole number from 1 to {}. The default is used: {}", name, max, defaultNumber);
        return defaultNumber;
    }
}
