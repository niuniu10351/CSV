package com.example.csvvalidator.csv;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 轻量 RFC 4180 风格 CSV 解析器（纯函数式实现，不依赖任何第三方 CSV 库）。
 *
 * <ul>
 *   <li>字段以逗号分隔，记录以 LF / CRLF / CR 结束；</li>
 *   <li>双引号包裹的字段中可以包含逗号、换行，{@code ""} 表示一个字面双引号；</li>
 *   <li>引号字段前后允许出现多余的空格/制表符（Excel 手工编辑常见），这些空白视为格式字符被丢弃；</li>
 *   <li>空行会作为“单字段空行”返回，由调用方决定是否忽略；</li>
 *   <li>引号未闭合、非引号字段中出现引号、引号闭合后紧跟非法字符时抛出 {@link CsvParseException}，
 *       错误消息包含「第 N 行第 M 个字段」，便于定位。</li>
 * </ul>
 *
 * <p>实现是一个单指针状态机：每轮循环解析一个字段，然后根据当前字符是逗号、换行还是文件尾，
 * 决定“继续解析同一记录的下一个字段”还是“结束当前记录”。解析失败时异常消息直接带行号与字段序号，面向最终用户。</p>
 */
public final class CsvParser {

    private static final Logger log = LoggerFactory.getLogger(CsvParser.class);

    private CsvParser() {
    }

    /**
     * 把 CSV 文本解析为「记录 → 字段」的二维列表；返回的字段不做 trim，清理留给校验层。
     *
     * @param content 已解码的 CSV 文本（可包含 BOM 字符，由调用方处理）
     * @throws CsvParseException 引号语法错误，消息中包含出错的行号与字段序号
     */
    public static List<List<String>> parse(String content) throws CsvParseException {
        List<List<String>> records = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return records;
        }
        final int length = content.length();
        int i = 0;          // 当前扫描位置
        int line = 1;       // 当前物理行号，仅用于错误提示

        List<String> record = new ArrayList<>();   // 正在组装的记录
        StringBuilder field = new StringBuilder(); // 正在组装的字段

        while (true) {
            final int fieldNo = record.size() + 1; // 当前字段在记录内的序号（从 1 开始），仅用于错误提示

            // ---------- 第 1 步：解析一个字段 ----------
            // 宽容规则：如果字段开头的空格/制表符之后紧跟双引号，则按“引号字段”解析，并丢弃引号前的格式空白；
            // 例如 ` "孙七,实习",next` 等价于 `"孙七,实习",next`。若空白后不是引号，则仍按普通字段解析（空白原样保留，由校验层 trim）。
            int quotePos = i;
            while (quotePos < length && isInlineSpace(content.charAt(quotePos))) {
                quotePos++;
            }

            if (quotePos < length && content.charAt(quotePos) == '"') {
                // 引号字段：内部逗号、换行都是普通字符；连续的 "" 表示一个转义的双引号
                int startLine = line;
                i = quotePos + 1; // 跳过起始引号
                boolean closed = false;
                while (i < length) {
                    char c = content.charAt(i);
                    if (c == '"') {
                        if (i + 1 < length && content.charAt(i + 1) == '"') {
                            // "" → 字面双引号
                            field.append('"');
                            i += 2;
                        } else {
                            i++; // 跳过结束引号
                            closed = true;
                            break;
                        }
                    } else {
                        // 引号内的换行是字段内容的一部分，但仍要累加行号以便后续报错定位
                        if (c == '\n') {
                            line++;
                        }
                        field.append(c);
                        i++;
                    }
                }
                if (!closed) {
                    // 一直扫到文件尾都没有遇到结束引号
                    throw new CsvParseException("CSV 解析失败：第 " + startLine + " 行第 " + fieldNo
                            + " 个字段的引号未闭合");
                }
                // 结束引号后允许紧跟空格/制表符（如 `"张三" ,next`），同样视为格式空白丢弃
                while (i < length && isInlineSpace(content.charAt(i))) {
                    i++;
                }
                // 结束引号（及其后的空白）之后只允许出现逗号、换行或文件尾，否则视为语法错误
                if (i < length) {
                    char next = content.charAt(i);
                    if (next != ',' && next != '\n' && next != '\r') {
                        throw new CsvParseException("CSV 解析失败：第 " + startLine + " 行第 " + fieldNo
                                + " 个字段的引号闭合后存在多余字符（结束引号后只能跟逗号或换行）");
                    }
                }
            } else {
                // 非引号字段：从当前位置扫描到逗号/换行/文件尾；字段内容中的空白原样保留，中间出现双引号属于非法输入
                while (i < length) {
                    char c = content.charAt(i);
                    if (c == ',' || c == '\n' || c == '\r') {
                        break;
                    }
                    if (c == '"') {
                        throw new CsvParseException("CSV 解析失败：第 " + line + " 行第 " + fieldNo
                                + " 个字段中出现未转义的引号（字段内容含逗号时请用双引号包裹整个字段）");
                    }
                    field.append(c);
                    i++;
                }
            }

            // 当前字段解析完毕，挂到当前记录上
            record.add(field.toString());
            field.setLength(0);

            // ---------- 第 2 步：根据分隔符决定后续动作 ----------
            if (i >= length) {
                // 文件尾：收尾最后一条记录
                records.add(record);
                break;
            }
            char delimiter = content.charAt(i);
            if (delimiter == ',') {
                // 逗号：同一记录还有下一个字段，继续循环（空字段会被解析为空串）
                i++;
                if (i >= length) {
                    // 文件以逗号结尾：补一个空字段后结束
                    record.add("");
                    records.add(record);
                    break;
                }
                continue;
            }
            // 换行：当前记录结束，开启新记录
            records.add(record);
            record = new ArrayList<>();
            if (delimiter == '\r' && i + 1 < length && content.charAt(i + 1) == '\n') {
                i += 2; // CRLF 当作一个换行处理
            } else {
                i += 1; // 单独的 CR 或 LF
            }
            line++;
            if (i >= length) {
                // 以换行结尾的文件不再产生额外的空记录
                break;
            }
        }
        log.debug("CSV 解析完成：输入 {} 字符，得到 {} 条记录（含空行记录，由校验层过滤）", length, records.size());
        return records;
    }

    /** 字段内联空白：只把空格与制表符当作可忽略的格式空白 */
    private static boolean isInlineSpace(char c) {
        return c == ' ' || c == '\t';
    }
}
