package com.example.csvvalidator.validation;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.example.csvvalidator.csv.CsvParseException;
import com.example.csvvalidator.csv.CsvParser;

/**
 * 人员名单 CSV 校验核心逻辑（业务规则的唯一实现处，前端不做任何校验）。
 *
 * <p>处理顺序：解码（UTF-8，允许 BOM）→ CSV 解析 → 定位表头与必需列 → 逐条清理字段 →
 * 姓名/邮箱必填 → 非空邮箱格式 → 合格记录按邮箱去重（忽略大小写，保留第一条）。</p>
 */
@Component
public class RosterValidator {

    private static final Logger log = LoggerFactory.getLogger(RosterValidator.class);

    public static final String COL_NAME = "name";
    public static final String COL_EMAIL = "email";
    public static final String COL_DEPARTMENT = "department";

    /** 面向最终用户的错误文案；前端直接展示，invalid.csv 的 errors 列也直接输出这些文案 */
    public static final String MSG_NAME_REQUIRED = "姓名不能为空";
    public static final String MSG_EMAIL_REQUIRED = "邮箱不能为空";
    public static final String MSG_EMAIL_INVALID = "邮箱格式不正确";
    public static final String MSG_EMAIL_DUPLICATE_PREFIX = "邮箱与第 ";
    public static final String MSG_EMAIL_DUPLICATE_SUFFIX = " 条记录重复";

    /** 题目指定的邮箱格式正则（不追求 RFC 5322 完整性，完全按需求给定表达式判定） */
    public static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /** Unicode 字符 BOM（解码后若出现在文本开头会被移除） */
    private static final char BOM = '\uFEFF';

    /**
     * 校验上传的 CSV 原始字节。这是控制器和测试调用的入口。
     *
     * @throws ValidationException 文件级错误（空文件、编码非法、缺少必需列、无法解析等）
     */
    public ValidationResult validate(byte[] rawBytes) {
        log.info("开始校验 CSV：文件大小 {} 字节", rawBytes == null ? 0 : rawBytes.length);
        // 字节 → 文本的解码与校验规则解耦，便于直接用文本做单元测试
        String text = decodeUtf8(rawBytes);
        return validate(text);
    }

    /**
     * 校验已解码的 CSV 文本。
     */
    public ValidationResult validate(String text) {
        // ---------- 1. 基础检查：空内容、文本开头的 BOM 字符 ----------
        if (text == null) {
            log.warn("校验失败：文本为 null");
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }
        if (!text.isEmpty() && text.charAt(0) == BOM) {
            // 直接传入文本时（如测试）可能残留 BOM 字符，这里再剥一次
            text = text.substring(1);
        }

        // ---------- 2. CSV 解析：引号/逗号/换行等语法错误在此暴露 ----------
        List<List<String>> parsed;
        try {
            parsed = CsvParser.parse(text);
        } catch (CsvParseException e) {
            log.warn("校验失败：{}", e.getMessage());
            throw new ValidationException(e.getMessage());
        }

        // ---------- 3. 忽略空行及仅含空白的物理行（如 “   ”），但 “,, ” 这类多列空值行属于数据行 ----------
        List<List<String>> rows = new ArrayList<List<String>>();
        for (List<String> row : parsed) {
            if (!isBlankRow(row)) {
                rows.add(row);
            }
        }
        int skippedBlankRows = parsed.size() - rows.size();
        if (rows.isEmpty()) {
            // 文件非空但没有任何有效行（全为空白/空行）→ 按“缺少有效表头”提示，与零字节空文件区分开
            log.warn("校验失败：文件中没有有效表头行（解析出 {} 行，全部为空行或仅含空白）", parsed.size());
            throw new ValidationException("文件中缺少有效表头：未找到表头行，请检查文件内容后重新上传");
        }

        // ---------- 4. 表头：去除首尾空白后区分大小写匹配；列顺序不限，重复列名取第一列 ----------
        List<String> header = rows.get(0);
        Map<String, Integer> columnIndex = new HashMap<String, Integer>();
        for (int i = 0; i < header.size(); i++) {
            String column = clean(header.get(i));
            if (!columnIndex.containsKey(column)) {
                columnIndex.put(column, i);
            }
        }
        log.debug("表头解析结果：列数 {}，列名映射 {}", header.size(), columnIndex.keySet());

        // 三列缺一不可（department 允许为空值，但表头必须存在该列）
        List<String> missing = new ArrayList<String>();
        for (String required : new String[] {COL_NAME, COL_EMAIL, COL_DEPARTMENT}) {
            if (!columnIndex.containsKey(required)) {
                missing.add(required);
            }
        }
        if (!missing.isEmpty()) {
            log.warn("校验失败：表头缺少必需列 {}，实际表头 {}", missing, columnIndex.keySet());
            throw new ValidationException("CSV 缺少必需列：" + join(missing, "、")
                    + "；表头必须包含 name、email、department 三列（区分大小写，列顺序不限）");
        }

        int nameIdx = columnIndex.get(COL_NAME);
        int emailIdx = columnIndex.get(COL_EMAIL);
        int deptIdx = columnIndex.get(COL_DEPARTMENT);

        // ---------- 5. 逐条校验数据行（从表头后的第一条非空数据记录开始，序号记为 1） ----------
        List<ValidationRecord> records = new ArrayList<ValidationRecord>();
        // 已登记邮箱（小写）→ 首次出现的合格记录序号；只登记合格记录，用于去重并给出“与第 N 条重复”
        Map<String, Integer> firstOccurrence = new LinkedHashMap<String, Integer>();
        int rowNo = 0;

        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            rowNo++;

            // 清理：去首尾空白（含全角空格等），行内缺的列按空字符串处理
            String name = clean(cell(row, nameIdx));
            String email = clean(cell(row, emailIdx));
            String department = clean(cell(row, deptIdx));

            List<String> errors = new ArrayList<String>();

            // 5.1 必填检查：姓名、邮箱（两者可同时报错）
            if (name.isEmpty()) {
                errors.add(MSG_NAME_REQUIRED);
            }
            boolean emailEmpty = email.isEmpty();
            if (emailEmpty) {
                errors.add(MSG_EMAIL_REQUIRED);
            }

            // 5.2 邮箱格式检查：邮箱为空时只报告必填错误，不再追加格式错误
            if (!emailEmpty && !EMAIL_PATTERN.matcher(email).matches()) {
                errors.add(MSG_EMAIL_INVALID);
            }

            // 5.3 去重：仅对必填与格式均已通过（errors 为空）的记录执行；
            //     此前必填或格式不合格的记录既不占用邮箱，也不参与重复判定
            if (errors.isEmpty()) {
                // 比较时忽略大小写（Locale.ROOT 避免不同语言环境下的转换差异），输出仍保留原有大小写
                String key = email.toLowerCase(Locale.ROOT);
                Integer firstRowNo = firstOccurrence.get(key);
                if (firstRowNo != null) {
                    errors.add(MSG_EMAIL_DUPLICATE_PREFIX + firstRowNo + MSG_EMAIL_DUPLICATE_SUFFIX);
                } else {
                    firstOccurrence.put(key, rowNo);
                }
            }

            // errors 为空即合格，由 ValidationRecord 构造函数统一判定 valid
            records.add(new ValidationRecord(rowNo, name, email, department, errors));
        }

        ValidationResult result = new ValidationResult(records);
        log.info("校验完成：总记录 {} 条，合格 {} 条，不合格 {} 条（忽略空行 {} 行，文件 {} 字符）",
                result.getTotal(), result.getValidCount(), result.getInvalidCount(), skippedBlankRows, text.length());
        return result;
    }

    /**
     * 按 UTF-8 严格解码，允许文件开头的 BOM（EF BB BF）。
     * 非法字节序列会直接失败，而不是产出带乱码的“成功”结果。
     */
    public String decodeUtf8(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            log.warn("校验失败：上传内容为空（0 字节）");
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }
        // 识别并跳过 BOM 三个字节
        int offset = 0;
        if (rawBytes.length >= 3
                && (rawBytes[0] & 0xFF) == 0xEF
                && (rawBytes[1] & 0xFF) == 0xBB
                && (rawBytes[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        if (offset == rawBytes.length) {
            // 文件只包含 BOM，没有任何实际内容
            log.warn("校验失败：文件仅包含 BOM，没有实际内容");
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }
        // 二进制探测：文本文件不会包含 NUL（0x00）字节，图片/压缩包/UTF-16 等二进制内容会出现，
        // 先给出“不是文本”的格式提示，避免把二进制文件误报成 UTF-8 编码问题
        for (int i = offset; i < rawBytes.length; i++) {
            if (rawBytes[i] == 0) {
                log.warn("校验失败：文件包含 NUL 字节，疑似二进制文件（共 {} 字节，位置 {})", rawBytes.length, i);
                throw new ValidationException("文件内容不是有效的文本（疑似图片或其他二进制文件），请上传 UTF-8 编码的 CSV 文件");
            }
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(rawBytes, offset, rawBytes.length - offset)).toString();
        } catch (CharacterCodingException e) {
            log.warn("校验失败：文件不是有效的 UTF-8 编码（BOM 偏移 {}，总字节 {}）", offset, rawBytes.length);
            throw new ValidationException("文件不是有效的 UTF-8 编码，无法解析，请将文件另存为 UTF-8 编码后重试");
        }
    }

    /** 空行或仅含空白字符的物理行：解析后只有一个字段，且该字段清理后为空 */
    private static boolean isBlankRow(List<String> row) {
        return row.size() == 1 && clean(row.get(0)).isEmpty();
    }

    /** 取第 index 列的值；数据行字段数少于表头时按空字符串处理 */
    private static String cell(List<String> row, int index) {
        return index < row.size() ? row.get(index) : "";
    }

    /** 去除首尾空白（含全角空格 U+3000、不换行空格、BOM 等 Unicode 空白），中间内容原样保留 */
    static String clean(String value) {
        if (value == null) {
            return "";
        }
        int start = 0;
        int end = value.length();
        while (start < end && isBlankChar(value.charAt(start))) {
            start++;
        }
        while (end > start && isBlankChar(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean isBlankChar(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == BOM;
    }

    /** 用指定分隔符拼接字符串列表（用于拼接缺失列名、提示文案） */
    private static String join(List<String> items, String separator) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(separator);
            }
            sb.append(items.get(i));
        }
        return sb.toString();
    }
}
