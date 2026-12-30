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
        // 错误消息同时给出所在行与字段序号，方便定位
        assertTrue(e.getMessage().contains("第 2 行第 1 个字段"), e.getMessage());
        assertTrue(e.getMessage().contains("引号未闭合"));
    }

    @Test
    void strayQuoteInUnquotedFieldIsRejected() {
        CsvParseException e = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("name,email,department\n张\"三,zs@example.com,研发\n"));
        assertTrue(e.getMessage().contains("第 2 行第 1 个字段"), e.getMessage());
        assertTrue(e.getMessage().contains("未转义的引号"));
    }

    @Test
    void charactersAfterClosingQuoteAreRejected() {
        CsvParseException e = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("name,email,department\n\"张三\"x,zs@example.com,研发\n"));
        assertTrue(e.getMessage().contains("第 2 行第 1 个字段"), e.getMessage());
        assertTrue(e.getMessage().contains("引号闭合后存在多余字符"));
    }

    @Test
    void errorMessagePointsToTheRightFieldNumber() {
        // 第 1 行第 2 个字段的引号未闭合
        CsvParseException e = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("a,\"b\nc,d\n"));
        assertTrue(e.getMessage().contains("第 1 行第 2 个字段"), e.getMessage());

        // 第 2 行第 3 个字段出现未转义的引号
        CsvParseException e2 = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("a,b,c\n1,2,x\"y\n"));
        assertTrue(e2.getMessage().contains("第 2 行第 3 个字段"), e2.getMessage());
    }

    // ---------------------------------------------------------------- 引号前后的空白容错（D-05）

    @Test
    void toleratesSpacesBeforeOpeningQuote() throws Exception {
        List<List<String>> rows = CsvParser.parse(" \"孙七,实习\",sunqi@example.com, 研发 \n");
        assertEquals(1, rows.size());
        // 引号前的格式空白被丢弃；未加引号字段的空白原样保留（由校验层 trim）
        assertEquals(Arrays.asList("孙七,实习", "sunqi@example.com", " 研发 "), rows.get(0));
    }

    @Test
    void toleratesSpacesAfterClosingQuote() throws Exception {
        List<List<String>> rows = CsvParser.parse("\"张三\" ,zhangsan@example.com,研发\n\t\"李四\"\t, lisi@example.com,测试\n");
        assertEquals(2, rows.size());
        assertEquals(Arrays.asList("张三", "zhangsan@example.com", "研发"), rows.get(0));
        assertEquals(Arrays.asList("李四", " lisi@example.com", "测试"), rows.get(1));
    }

    @Test
    void quotedWhitespaceOnlyFieldStillParses() throws Exception {
        // “ , ” 两个全空白字段：引号前空白容忍不影响普通字段解析
        List<List<String>> rows = CsvParser.parse(" , \n");
        assertEquals(1, rows.size());
        assertEquals(Arrays.asList(" ", " "), rows.get(0));

        List<List<String>> quoted = CsvParser.parse("\"  \",x\n");
        assertEquals(Arrays.asList("  ", "x"), quoted.get(0));
    }

    @Test
    void textAfterClosingQuoteWithSpaceIsStillRejected() {
        CsvParseException e = assertThrows(CsvParseException.class,
                () -> CsvParser.parse("\"张三\" x,zs@example.com,研发\n"));
        assertTrue(e.getMessage().contains("第 1 行第 1 个字段"), e.getMessage());
        assertTrue(e.getMessage().contains("多余字符"));
    }
}
