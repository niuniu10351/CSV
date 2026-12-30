package com.example.csvvalidator.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void escapesCommaQuoteAndNewline() {
        assertEquals("plain", CsvWriter.escape("plain"));
        assertEquals("\"孙七,实习\"", CsvWriter.escape("孙七,实习"));
        assertEquals("\"a\"\"b\"", CsvWriter.escape("a\"b"));
        assertEquals("\"第一行\n第二行\"", CsvWriter.escape("第一行\n第二行"));
        assertEquals("", CsvWriter.escape(""));
        assertEquals("", CsvWriter.escape(null));
    }

    @Test
    void writesHeaderOnlyWhenNoRecords() {
        String csv = CsvWriter.write(Collections.singletonList(new String[] {"name", "email", "department"}));
        assertEquals("name,email,department\n", csv);
    }

    @Test
    void writesMultipleRowsWithLf() {
        String csv = CsvWriter.write(Arrays.asList(
                new String[] {"name", "email", "department"},
                new String[] {"孙七,实习", "sunqi@example.com", "研发"}));
        assertEquals("name,email,department\n\"孙七,实习\",sunqi@example.com,研发\n", csv);
    }
}
