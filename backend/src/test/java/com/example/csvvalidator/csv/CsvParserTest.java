package com.example.csvvalidator.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class CsvParserTest {

    @Test
    void parsesPlainRowsAndPreservesTrailingEmptyField() throws Exception {
        List<List<String>> rows = CsvParser.parse("a,b,c\n1,2,\n");
        assertEquals(2, rows.size());
        assertEquals(Arrays.asList("a", "b", "c"), rows.get(0));
        assertEquals(Arrays.asList("1", "2", ""), rows.get(1));
    }

    @Test
    void parsesCommaInsideQuotes() throws Exception {
        List<List<String>> rows = CsvParser.parse("\"孙七,实习\",sunqi@example.com,研发\n");
        assertEquals(1, rows.size());
        assertEquals(Arrays.asList("孙七,实习", "sunqi@example.com", "研发"), rows.get(0));
    }

    @Test
    void parsesEscapedQuotesAndNewlineInsideQuotes() throws Exception {
        List<List<String>> rows = CsvParser.parse("\"张\"\"三\"\"\",\"研发\n二组\"\n");
        assertEquals(1, rows.size());
        assertEquals("张\"三\"", rows.get(0).get(0));
        assertEquals("研发\n二组", rows.get(0).get(1));
    }

    @Test
    void handlesCrlfCrAndNoTrailingNewline() throws Exception {
        List<List<String>> crlf = CsvParser.parse("a,b\r\nc,d\r\n");
        assertEquals(2, crlf.size());
        assertEquals(Arrays.asList("c", "d"), crlf.get(1));

        List<List<String>> cr = CsvParser.parse("a,b\rc,d");
        assertEquals(2, cr.size());
        assertEquals(Arrays.asList("c", "d"), cr.get(1));
    }

    @Test
    void handlesFileEndingWithComma() throws Exception {
        List<List<String>> rows = CsvParser.parse("a,b,");
        assertEquals(1, rows.size());
        assertEquals(Arrays.asList("a", "b", ""), rows.get(0));
    }

    @Test
    void emptyLinesAreReturnedAsSingleEmptyField() throws Exception {
        List<List<String>> rows = CsvParser.parse("a,b\n\n   \n,, \n");
        assertEquals(4, rows.size());
        assertEquals(Arrays.asList(""), rows.get(1));
        assertEquals(Arrays.asList("   "), rows.get(2));
        assertEquals(Arrays.asList("", "", " "), rows.get(3));
    }

    @Test
    void emptyInputReturnsNoRows() throws Exception {
        assertTrue(CsvParser.parse("").isEmpty());
        assertTrue(CsvParser.parse(null).isEmpty());
    }

    @Test
    void unclosedQuoteIsRejected() {
        CsvParseException e = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("name,email,department\n\"孙七,实习,sunqi@example.com,研发\n"));
        assertTrue(e.getMessage().contains("第 2 行"));
        assertTrue(e.getMessage().contains("引号未闭合"));
    }

    @Test
    void strayQuoteInUnquotedFieldIsRejected() {
        CsvParseException e = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("name,email,department\n张\"三,zs@example.com,研发\n"));
        assertTrue(e.getMessage().contains("第 2 行"));
    }

    @Test
    void charactersAfterClosingQuoteAreRejected() {
        CsvParseException e = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("name,email,department\n\"张三\"x,zs@example.com,研发\n"));
        assertTrue(e.getMessage().contains("引号闭合后存在多余字符"));
    }
}
