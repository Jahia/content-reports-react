package org.jahia.modules.contentreports.util;

import org.apache.commons.lang3.StringUtils;

/**
 * Writes a value of a request in the log of the server.
 */
public final class LogText {

    static final int MAX_LENGTH = 500;

    private LogText() {
    }

    /**
     * @param value the value, or null
     * @return the value on one line, shortened when it is long
     */
    public static String of(String value) {
        return StringUtils.abbreviate(String.valueOf(value), MAX_LENGTH).replaceAll("[\\p{Cntrl}\\u0085\\u2028\\u2029]", "_");
    }
}
