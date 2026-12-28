package org.jahia.modules.contentreports.util;

import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Writes CSV that opens the same way in all spreadsheet languages.
 */
public final class Csv {

    /** Where a cell can start: some languages separate the cells with a semicolon. */
    private static final Pattern FORMULA_START = Pattern.compile("(?:^|(?<=[;\\t\\r\\n]))(?=[\\s\\p{Z}\"]*[=+\\-@])");
    private static final String CELL_SEPARATORS = ",;\t\r\n";
    private static final String FORMULA_CHARACTERS = "=+-@";
    private static final String TEXT_MARK = "'";

    private Csv() {
    }

    /**
     * @param values the cells, a null is an empty cell
     * @return the row, with its line break
     */
    public static String row(List<String> values) {
        return values.stream().map(Csv::cell).collect(Collectors.joining(",", "", "\n"));
    }

    /**
     * @param value the text of the cell, or null
     * @return the cell, quoted when needed, and marked as text when it starts like a formula
     */
    public static String cell(String value) {
        final String safeText = markFormulas(StringUtils.defaultString(value));
        if (StringUtils.containsAny(safeText, ',', '"', '\n', '\r')) {
            return "\"" + safeText.replace("\"", "\"\"") + "\"";
        }
        return safeText;
    }

    /**
     * Marks the cells that start like a formula as text. A cell that has its mark stays the same.
     *
     * @param csv the content of a file
     */
    public static String markCells(String csv) {
        final StringBuilder marked = new StringBuilder(csv.length());
        boolean isCellStart = true;
        for (int i = 0; i < csv.length(); i++) {
            final char character = csv.charAt(i);
            if (CELL_SEPARATORS.indexOf(character) >= 0) {
                isCellStart = true;
            } else if (!isBlankOrQuote(character)) {
                if (isCellStart && FORMULA_CHARACTERS.indexOf(character) >= 0) {
                    marked.append(TEXT_MARK);
                }
                isCellStart = false;
            }
            marked.append(character);
        }
        return marked.toString();
    }

    private static boolean isBlankOrQuote(char character) {
        return character == '"' || Character.isWhitespace(character) || Character.isSpaceChar(character);
    }

    private static String markFormulas(String text) {
        final String safeText = FORMULA_START.matcher(text).replaceAll(TEXT_MARK);
        return StringUtils.startsWithAny(safeText, "\t", "\r", "\n") ? TEXT_MARK + safeText : safeText;
    }
}
