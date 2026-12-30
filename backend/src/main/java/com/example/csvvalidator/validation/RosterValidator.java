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

import org.springframework.stereotype.Component;

import com.example.csvvalidator.csv.CsvParseException;
import com.example.csvvalidator.csv.CsvParser;

/**
 * 人员名单 CSV 校验核心逻辑。
 *
 * <p>处理顺序：解码（UTF-8，允许 BOM）→ CSV 解析 → 定位表头与必需列 → 逐条清理字段 →
 * 姓名/邮箱必填 → 非空邮箱格式 → 合格记录按邮箱去重（忽略大小写，保留第一条）。</p>
 */
@Component
public class RosterValidator {

    public static final String COL_NAME = "name";
    public static final String COL_EMAIL = "email";
    public static final String COL_DEPARTMENT = "department";

    public static final String MSG_NAME_REQUIRED = "姓名不能为空";
    public static final String MSG_EMAIL_REQUIRED = "邮箱不能为空";
    public static final String MSG_EMAIL_INVALID = "邮箱格式不正确";
    public static final String MSG_EMAIL_DUPLICATE_PREFIX = "邮箱与第 ";
    public static final String MSG_EMAIL_DUPLICATE_SUFFIX = " 条记录重复";

    /** 题目指定的邮箱格式正则 */
    public static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private static final char BOM = '\uFEFF';

    /**
     * 校验上传的 CSV 原始字节。
     *
     * @throws ValidationException 文件级错误（空文件、编码非法、缺少必需列等）
     */
    public ValidationResult validate(byte[] rawBytes) {
        String text = decodeUtf8(rawBytes);
        return validate(text);
    }

    /**
     * 校验已解码的 CSV 文本。
     */
    public ValidationResult validate(String text) {
        if (text == null) {
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }
        if (!text.isEmpty() && text.charAt(0) == BOM) {
            text = text.substring(1);
        }

        List<List<String>> parsed;
        try {
            parsed = CsvParser.parse(text);
        } catch (CsvParseException e) {
            throw new ValidationException(e.getMessage());
        }

        // 忽略空行及仅含空白的物理行
        List<List<String>> rows = new ArrayList<List<String>>();
        for (List<String> row : parsed) {
            if (!isBlankRow(row)) {
                rows.add(row);
            }
        }
        if (rows.isEmpty()) {
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }

        // 表头：去除首尾空白，区分大小写
        List<String> header = rows.get(0);
        Map<String, Integer> columnIndex = new HashMap<String, Integer>();
        for (int i = 0; i < header.size(); i++) {
            String column = clean(header.get(i));
            if (!columnIndex.containsKey(column)) {
                columnIndex.put(column, i);
            }
        }

        List<String> missing = new ArrayList<String>();
        for (String required : new String[] {COL_NAME, COL_EMAIL, COL_DEPARTMENT}) {
            if (!columnIndex.containsKey(required)) {
                missing.add(required);
            }
        }
        if (!missing.isEmpty()) {
            throw new ValidationException("CSV 缺少必需列：" + join(missing, "、")
                    + "；表头必须包含 name、email、department 三列（区分大小写，列顺序不限）");
        }

        int nameIdx = columnIndex.get(COL_NAME);
        int emailIdx = columnIndex.get(COL_EMAIL);
        int deptIdx = columnIndex.get(COL_DEPARTMENT);

        List<ValidationRecord> records = new ArrayList<ValidationRecord>();
        // 邮箱（小写）→ 首次出现的合格记录序号
        Map<String, Integer> firstOccurrence = new LinkedHashMap<String, Integer>();
        int rowNo = 0;

        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            rowNo++;

            String name = clean(cell(row, nameIdx));
            String email = clean(cell(row, emailIdx));
            String department = clean(cell(row, deptIdx));

            List<String> errors = new ArrayList<String>();

            // 1. 必填检查：姓名、邮箱
            if (name.isEmpty()) {
                errors.add(MSG_NAME_REQUIRED);
            }
            boolean emailEmpty = email.isEmpty();
            if (emailEmpty) {
                errors.add(MSG_EMAIL_REQUIRED);
            }

            // 2. 非空邮箱的格式检查（邮箱为空时只报告必填错误）
            if (!emailEmpty && !EMAIL_PATTERN.matcher(email).matches()) {
                errors.add(MSG_EMAIL_INVALID);
            }

            // 3. 仅对必填与格式均已通过的记录按邮箱去重（忽略大小写，保留第一条）；
            //    此前必填或格式不合格的记录既不占用邮箱，也不参与重复判定
            if (errors.isEmpty()) {
                String key = email.toLowerCase(Locale.ROOT);
                Integer firstRowNo = firstOccurrence.get(key);
                if (firstRowNo != null) {
                    errors.add(MSG_EMAIL_DUPLICATE_PREFIX + firstRowNo + MSG_EMAIL_DUPLICATE_SUFFIX);
                } else {
                    firstOccurrence.put(key, rowNo);
                }
            }

            records.add(new ValidationRecord(rowNo, name, email, department, errors));
        }

        return new ValidationResult(records);
    }

    /**
     * 按 UTF-8 严格解码，允许文件开头的 BOM。
     */
    public String decodeUtf8(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }
        int offset = 0;
        if (rawBytes.length >= 3
                && (rawBytes[0] & 0xFF) == 0xEF
                && (rawBytes[1] & 0xFF) == 0xBB
                && (rawBytes[2] & 0xFF) == 0xBF) {
            offset = 3;
        }
        if (offset == rawBytes.length) {
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(rawBytes, offset, rawBytes.length - offset)).toString();
        } catch (CharacterCodingException e) {
            throw new ValidationException("文件不是有效的 UTF-8 编码，无法解析，请将文件另存为 UTF-8 编码后重试");
        }
    }

    /** 空行或仅含空白字符的物理行（解析后只有一个空字段） */
    private static boolean isBlankRow(List<String> row) {
        return row.size() == 1 && clean(row.get(0)).isEmpty();
    }

    private static String cell(List<String> row, int index) {
        return index < row.size() ? row.get(index) : "";
    }

    /** 去除首尾空白（含全角空格、不换行空格等 Unicode 空白） */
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
