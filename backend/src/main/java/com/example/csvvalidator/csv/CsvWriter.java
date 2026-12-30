package com.example.csvvalidator.csv;

import java.util.List;

/**
 * 简单 CSV 序列化（RFC 4180 转义规则）：字段含逗号、双引号、换行时加引号并转义，
 * 行分隔符使用 LF，内容由调用方按 UTF-8 编码输出（不带 BOM）。与 {@link CsvParser} 互为逆操作。
 */
public final class CsvWriter {

    private CsvWriter() {
    }

    /**
     * 把「行 → 列」数据序列化为 CSV 文本，每行以 '\n' 结尾（包括最后一行）。
     *
     * @param rows 第一行通常是表头；空列表返回空字符串
     */
    public static String write(List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        for (String[] row : rows) {
            for (int c = 0; c < row.length; c++) {
                if (c > 0) {
                    // 列与列之间用逗号分隔，字段内部的分隔符由 escape 负责转义
                    sb.append(',');
                }
                sb.append(escape(row[c]));
            }
            // 使用 LF 而非 CRLF，便于跨平台与逐行比对；每行都以换行结束
            sb.append('\n');
        }
        return sb.toString();
    }

    /**
     * 单个字段的转义：不需要引号时原样返回；需要时整体加双引号，并把内部的 " 写成 ""。
     * 空值（null / ""）输出为空串，不额外加引号，保证空单元格在下载文件中就是“两个逗号之间什么都没有”。
     */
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
