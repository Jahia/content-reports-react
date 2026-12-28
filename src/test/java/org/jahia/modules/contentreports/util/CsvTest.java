package org.jahia.modules.contentreports.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The text of a cell stays a text in all spreadsheet languages.
 */
class CsvTest {

    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+1", "-1", "@SUM(A1)", "\t=1+1", "\r=1+1", "\n=1+1", " =1+1", "\u00a0=1+1", "\tplain"})
    void marksAValueThatStartsLikeAFormulaAsText(String value) {
        final String cell = Csv.cell(value);

        assertTrue(cell.startsWith("'") || cell.startsWith("\"'"), cell);
    }

    /** Some languages separate the cells with a semicolon. */
    @ParameterizedTest
    @ValueSource(strings = {"x;=1+1", "x; =1+1", "x;\"=1+1", "x\t=1+1", "x\n=1+1", "\n=1+1", "x\";\"=1+1"})
    void marksEachPartOfAValueWithSeparators(String value) {
        for (String part : Csv.cell(value).split("[;\t\r\n]")) {
            assertFalse(part.replaceAll("[\\s\"]", "").matches("[=+@-].*"), Csv.cell(value));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"alice", "a=b", "jean-luc", "a@example.com", " alice", "a;b", "a; b-c"})
    void keepsAnOrdinaryValue(String value) {
        assertEquals(value, Csv.cell(value));
    }

    @Test
    void quotesSeparatorsQuotesAndLineBreaks() {
        assertEquals("\"a,b\"", Csv.cell("a,b"));
        assertEquals("\"a\"\"b\"", Csv.cell("a\"b"));
        assertEquals("\"a\nb\"", Csv.cell("a\nb"));
    }

    @Test
    void writesNullAsAnEmptyCell() {
        assertEquals("", Csv.cell(null));
    }

    @Test
    void joinsTheCellsOfARow() {
        assertEquals("a,,\"b,c\"\n", Csv.row(Arrays.asList("a", null, "b,c")));
    }

    @Test
    void marksTheCellsOfAFile() {
        assertEquals("'=1,\"'=2,b\",a;'+3\n '-4,\"\n'@5\"\n", Csv.markCells("=1,\"=2,b\",a;+3\n -4,\"\n@5\"\n"));
    }

    @Test
    void keepsAFileThatHasItsMarks() {
        final String file = Csv.row(Arrays.asList("=1", "x;=2", "a,b", "\t=3", "jean-luc", "a@example.com", null))
                + Csv.row(Arrays.asList("a\"b", " alice", "[editors, -archive]", "Paris, +33 1 23", "a\", =b"));

        assertEquals(file, Csv.markCells(file));
    }

    @Test
    void readsALongFileOnce() {
        final String file = "\n".repeat(2_000_000);

        assertEquals(file, assertTimeout(Duration.ofSeconds(5), () -> Csv.markCells(file)));
    }
}
