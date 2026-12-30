package com.example.csvvalidator.csv;

import java.util.List;

/**
 * 简单 CSV 序列化：字段含逗号、双引号、换行时加引号并转义，行分隔符使用 LF，输出 UTF-8（无 BOM）。
 */
public final class CsvWriter {

    private CsvWriter() {
    }

    public static String write(List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        for (String[] row : rows) {
            for (int c = 0; c < row.length; c++) {
                if (c > 0) {
                    sb.append(',');
                }
                sb.append(escape(row[c]));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public static String escape(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        boolean needQuote = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needQuote) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
