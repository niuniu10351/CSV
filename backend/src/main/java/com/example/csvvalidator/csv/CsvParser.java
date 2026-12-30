package com.example.csvvalidator.csv;

import java.util.ArrayList;
import java.util.List;

/**
 * 轻量 RFC 4180 风格 CSV 解析器。
 *
 * <ul>
 *   <li>字段以逗号分隔，记录以 LF / CRLF / CR 结束；</li>
 *   <li>双引号包裹的字段中可以包含逗号、换行，{@code ""} 表示一个字面双引号；</li>
 *   <li>空行会作为“单字段空行”返回，由调用方决定是否忽略；</li>
 *   <li>引号未闭合、非引号字段中出现引号、引号闭合后紧跟非法字符时抛出 {@link CsvParseException}。</li>
 * </ul>
 */
public final class CsvParser {

    private CsvParser() {
    }

    public static List<List<String>> parse(String content) throws CsvParseException {
        List<List<String>> records = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return records;
        }
        final int length = content.length();
        int i = 0;
        int line = 1;

        List<String> record = new ArrayList<>();
        StringBuilder field = new StringBuilder();

        while (true) {
            // ---------- 解析一个字段 ----------
            if (i < length && content.charAt(i) == '"') {
                int startLine = line;
                i++; // 跳过起始引号
                boolean closed = false;
                while (i < length) {
                    char c = content.charAt(i);
                    if (c == '"') {
                        if (i + 1 < length && content.charAt(i + 1) == '"') {
                            field.append('"');
                            i += 2;
                        } else {
                            i++; // 跳过结束引号
                            closed = true;
                            break;
                        }
                    } else {
                        if (c == '\n') {
                            line++;
                        }
                        field.append(c);
                        i++;
                    }
                }
                if (!closed) {
                    throw new CsvParseException("CSV 解析失败：第 " + startLine + " 行的引号未闭合");
                }
                if (i < length) {
                    char next = content.charAt(i);
                    if (next != ',' && next != '\n' && next != '\r') {
                        throw new CsvParseException("CSV 解析失败：第 " + startLine + " 行引号闭合后存在多余字符");
                    }
                }
            } else {
                while (i < length) {
                    char c = content.charAt(i);
                    if (c == ',' || c == '\n' || c == '\r') {
                        break;
                    }
                    if (c == '"') {
                        throw new CsvParseException("CSV 解析失败：第 " + line + " 行的字段中出现未转义的引号");
                    }
                    field.append(c);
                    i++;
                }
            }

            record.add(field.toString());
            field.setLength(0);

            // ---------- 字段结束：判断分隔符 ----------
            if (i >= length) {
                records.add(record);
                break;
            }
            char delimiter = content.charAt(i);
            if (delimiter == ',') {
                i++;
                if (i >= length) {
                    // 文件以逗号结尾：补一个空字段后结束
                    record.add("");
                    records.add(record);
                    break;
                }
                continue;
            }
            // 换行：记录结束
            records.add(record);
            record = new ArrayList<>();
            if (delimiter == '\r' && i + 1 < length && content.charAt(i + 1) == '\n') {
                i += 2;
            } else {
                i += 1;
            }
            line++;
            if (i >= length) {
                // 以换行结尾的文件不再产生额外的空记录
                break;
            }
        }
        return records;
    }
}
