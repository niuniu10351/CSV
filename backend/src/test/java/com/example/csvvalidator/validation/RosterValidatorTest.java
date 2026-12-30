package com.example.csvvalidator.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.csvvalidator.TestSamples;

class RosterValidatorTest {

    private final RosterValidator validator = new RosterValidator();

    // ---------------------------------------------------------------- 统一验收样例

    @Test
    void sampleFileProducesExpectedStatistics() throws IOException {
        ValidationResult result = validator.validate(TestSamples.bytes("sample.csv"));

        assertEquals(6, result.getTotal());
        assertEquals(3, result.getValidCount());
        assertEquals(3, result.getInvalidCount());
        assertEquals(6, result.getRecords().size());
        assertEquals(result.getTotal(), result.getValidCount() + result.getInvalidCount());

        ValidationRecord r1 = result.getRecords().get(0);
        assertEquals(1, r1.getRowNo());
        assertTrue(r1.isValid());
        assertEquals("张三", r1.getName());
        assertEquals("zhangsan@example.com", r1.getEmail());
        assertEquals("研发", r1.getDepartment());

        ValidationRecord r2 = result.getRecords().get(1);
        assertEquals(2, r2.getRowNo());
        assertTrue(r2.isValid());
        assertEquals("李四", r2.getName());
        assertEquals("lisi@example.com", r2.getEmail());
        assertEquals("测试", r2.getDepartment());

        // 第 3 条：邮箱两侧空格被清理，大小写不同的 ZHANGSAN@example.com 与第 1 条重复
        ValidationRecord r3 = result.getRecords().get(2);
        assertEquals(3, r3.getRowNo());
        assertFalse(r3.isValid());
        assertEquals("王五", r3.getName());
        assertEquals("ZHANGSAN@example.com", r3.getEmail());
        assertEquals("运营", r3.getDepartment());
        assertEquals(Collections.singletonList("邮箱与第 1 条记录重复"), r3.getErrors());

        // 第 4 条：姓名为空
        ValidationRecord r4 = result.getRecords().get(3);
        assertEquals(4, r4.getRowNo());
        assertFalse(r4.isValid());
        assertEquals("", r4.getName());
        assertEquals("empty@example.com", r4.getEmail());
        assertEquals(Collections.singletonList("姓名不能为空"), r4.getErrors());

        // 第 5 条：邮箱格式错误
        ValidationRecord r5 = result.getRecords().get(4);
        assertEquals(5, r5.getRowNo());
        assertFalse(r5.isValid());
        assertEquals("赵六", r5.getName());
        assertEquals(Collections.singletonList("邮箱格式不正确"), r5.getErrors());

        // 第 6 条：引号内逗号的姓名完整保留
        ValidationRecord r6 = result.getRecords().get(5);
        assertEquals(6, r6.getRowNo());
        assertTrue(r6.isValid());
        assertEquals("孙七,实习", r6.getName());
        assertEquals("sunqi@example.com", r6.getEmail());
        assertEquals("研发", r6.getDepartment());

        List<Integer> validRowNos = result.getRecords().stream()
                .filter(ValidationRecord::isValid).map(ValidationRecord::getRowNo).collect(java.util.stream.Collectors.toList());
        assertEquals(Arrays.asList(1, 2, 6), validRowNos);
    }

    // ---------------------------------------------------------------- 必填 / 格式 / 多错误

    @Test
    void missingNameAndMissingEmailReportBothErrors() {
        ValidationResult result = validator.validate("name,email,department\n,,\n");
        assertEquals(1, result.getTotal());
        assertEquals(0, result.getValidCount());
        assertEquals(1, result.getInvalidCount());
        ValidationRecord r = result.getRecords().get(0);
        assertEquals(1, r.getRowNo());
        assertFalse(r.isValid());
        assertEquals(Arrays.asList("姓名不能为空", "邮箱不能为空"), r.getErrors());
    }

    @Test
    void emptyEmailOnlyReportsRequiredError() {
        String csv = "name,email,department\n张三,,研发\n李四,   ,测试\n";
        ValidationResult result = validator.validate(csv);
        assertEquals(2, result.getTotal());
        assertEquals(0, result.getValidCount());
        for (ValidationRecord r : result.getRecords()) {
            assertFalse(r.isValid());
            assertEquals(Collections.singletonList("邮箱不能为空"), r.getErrors());
            assertEquals("", r.getEmail());
        }
    }

    @Test
    void invalidEmailReportsFormatErrorOnly() {
        ValidationResult result = validator.validate("name,email,department\n赵六,invalid-email,财务\n");
        ValidationRecord r = result.getRecords().get(0);
        assertEquals(Collections.singletonList("邮箱格式不正确"), r.getErrors());
    }

    @Test
    void recordsAllProblemsWhenNameAndEmailAreBothInvalid() {
        ValidationResult result = validator.validate("name,email,department\n,bad-email,研发\n");
        assertEquals(Arrays.asList("姓名不能为空", "邮箱格式不正确"), result.getRecords().get(0).getErrors());
    }

    @Test
    void emailFormatFollowsGivenRegex() {
        String csv = "name,email,department\n"
                + "甲,a@b.c,研发\n"
                + "乙,a b@c.com,研发\n"
                + "丙,a@b,研发\n"
                + "丁,a@@b.com,研发\n"
                + "戊,a.b@c.d.ef,研发\n"
                + "己,@b.com,研发\n";
        ValidationResult result = validator.validate(csv);
        assertTrue(result.getRecords().get(0).isValid());
        assertFalse(result.getRecords().get(1).isValid());
        assertFalse(result.getRecords().get(2).isValid());
        assertEquals(Arrays.asList("邮箱格式不正确"), result.getRecords().get(1).getErrors());
        assertEquals(Arrays.asList("邮箱格式不正确"), result.getRecords().get(2).getErrors());
        // a@@b.com 中第二个 @ 不满足 [^\s@]+，按题目给定正则判定为不合格
        assertFalse(result.getRecords().get(3).isValid());
        assertEquals(Arrays.asList("邮箱格式不正确"), result.getRecords().get(3).getErrors());
        // a.b@c.d.ef 满足正则
        assertTrue(result.getRecords().get(4).isValid());
        // @b.com 缺少 @ 前的非空部分
        assertFalse(result.getRecords().get(5).isValid());
        assertEquals(2, result.getValidCount());
    }

    // ---------------------------------------------------------------- 去重

    @Test
    void duplicateEmailsAreDetectedIgnoringCaseAndFirstIsKept() {
        String csv = "name,email,department\n"
                + "张三,A@Example.com,研发\n"
                + "李四,a@example.com,运营\n"
                + "王五,A@EXAMPLE.COM,测试\n";
        ValidationResult result = validator.validate(csv);
        assertEquals(3, result.getTotal());
        assertEquals(1, result.getValidCount());
        assertEquals(2, result.getInvalidCount());
        assertTrue(result.getRecords().get(0).isValid());
        assertEquals("A@Example.com", result.getRecords().get(0).getEmail());
        assertEquals(Collections.singletonList("邮箱与第 1 条记录重复"), result.getRecords().get(1).getErrors());
        assertEquals(Collections.singletonList("邮箱与第 1 条记录重复"), result.getRecords().get(2).getErrors());
        // 重复记录保留原有大小写
        assertEquals("a@example.com", result.getRecords().get(1).getEmail());
        assertEquals("A@EXAMPLE.COM", result.getRecords().get(2).getEmail());
    }

    @Test
    void invalidRecordDoesNotOccupyEmail() {
        String csv = "name,email,department\n"
                + ",dup@example.com,研发\n"
                + "张三,DUP@example.com,研发\n"
                + "李四,bad-email,研发\n"
                + "王五,dup@example.com,运营\n";
        ValidationResult result = validator.validate(csv);
        assertEquals(4, result.getTotal());
        // 第 1 条姓名缺失不占用邮箱，第 2 条同邮箱合格；第 4 条与第 2 条重复
        assertEquals(Collections.singletonList("姓名不能为空"), result.getRecords().get(0).getErrors());
        assertTrue(result.getRecords().get(1).isValid());
        assertEquals(Collections.singletonList("邮箱格式不正确"), result.getRecords().get(2).getErrors());
        assertEquals(Collections.singletonList("邮箱与第 2 条记录重复"), result.getRecords().get(3).getErrors());
        // 仅第 2 条合格（第 1 条姓名缺失、第 3 条格式错误、第 4 条重复）
        assertEquals(1, result.getValidCount());
    }

    // ---------------------------------------------------------------- 解析 / 编码 / 结构

    @Test
    void bomIsAccepted() {
        byte[] body = ("name,email,department\n张三,zhangsan@example.com,研发\n").getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[body.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(body, 0, withBom, 3, body.length);

        ValidationResult result = validator.validate(withBom);
        assertEquals(1, result.getTotal());
        assertEquals(1, result.getValidCount());
        assertEquals("张三", result.getRecords().get(0).getName());
        assertEquals("研发", result.getRecords().get(0).getDepartment());
    }

    @Test
    void sampleWithBomFileWorks() throws IOException {
        ValidationResult result = validator.validate(TestSamples.bytes("with-bom.csv"));
        assertEquals(6, result.getTotal());
        assertEquals(3, result.getValidCount());
        assertEquals(3, result.getInvalidCount());
    }

    @Test
    void blankLinesAreIgnoredButCommaOnlyRowsAreValidated() {
        String csv = "name,email,department\n"
                + "\n"
                + "   \n"
                + ",, \n"
                + "张三,zhangsan@example.com,研发\n"
                + "\n";
        ValidationResult result = validator.validate(csv);
        assertEquals(2, result.getTotal());
        assertEquals(1, result.getValidCount());
        assertEquals(1, result.getInvalidCount());
        ValidationRecord first = result.getRecords().get(0);
        assertEquals(1, first.getRowNo());
        assertFalse(first.isValid());
        assertEquals(Arrays.asList("姓名不能为空", "邮箱不能为空"), first.getErrors());
        assertEquals(2, result.getRecords().get(1).getRowNo());
        assertTrue(result.getRecords().get(1).isValid());
    }

    @Test
    void fieldsAreTrimmedIncludingFullWidthSpaces() {
        String csv = "name,email,department\n 张三 ,\t zhangsan@example.com \u3000, 研发 \n";
        ValidationResult result = validator.validate(csv);
        ValidationRecord r = result.getRecords().get(0);
        assertTrue(r.isValid());
        assertEquals("张三", r.getName());
        assertEquals("zhangsan@example.com", r.getEmail());
        assertEquals("研发", r.getDepartment());
    }

    @Test
    void quotedFieldsWithCommaArePreserved() {
        String csv = "name,email,department\n\"孙七,实习\",sunqi@example.com,\"研发,一组\"\n";
        ValidationResult result = validator.validate(csv);
        ValidationRecord r = result.getRecords().get(0);
        assertTrue(r.isValid());
        assertEquals("孙七,实习", r.getName());
        assertEquals("研发,一组", r.getDepartment());
    }

    /** D-05：引号字段前后多出的空格/制表符应被容忍，不再导致整份文件解析失败 */
    @Test
    void quotedFieldsWithSurroundingSpacesAreAccepted() {
        String csv = "name,email,department\n"
                + " \"孙七,实习\",sunqi@example.com,研发\n"
                + "\"张三\" ,zhangsan@example.com, 研发 \n"
                + "\t\"李四\"\t,lisi@example.com,测试\n";
        ValidationResult result = validator.validate(csv);
        assertEquals(3, result.getTotal());
        assertEquals(3, result.getValidCount());
        assertEquals("孙七,实习", result.getRecords().get(0).getName());
        assertEquals("张三", result.getRecords().get(1).getName());
        assertEquals("研发", result.getRecords().get(1).getDepartment());
        assertEquals("李四", result.getRecords().get(2).getName());
    }

    /** D-07：含分隔符的全空白行（如 “ , ”）属于数据行，参与校验并占用记录序号 */
    @Test
    void rowWithOnlySeparatorsAndSpacesIsStillValidated() {
        String csv = "name,email,department\n"
                + "甲,a1@example.com,研发\n"
                + " , \n"
                + "乙,a2@example.com,测试\n";
        ValidationResult result = validator.validate(csv);
        assertEquals(3, result.getTotal());
        assertEquals(2, result.getValidCount());
        assertEquals(1, result.getInvalidCount());
        ValidationRecord second = result.getRecords().get(1);
        assertEquals(2, second.getRowNo());
        assertFalse(second.isValid());
        assertEquals(Arrays.asList("姓名不能为空", "邮箱不能为空"), second.getErrors());
        assertEquals(3, result.getRecords().get(2).getRowNo());
        assertTrue(result.getRecords().get(2).isValid());
    }

    @Test
    void missingFieldsInAShortRowAreTreatedAsEmpty() {
        ValidationResult result = validator.validate("name,email,department\n张三\n");
        ValidationRecord r = result.getRecords().get(0);
        assertFalse(r.isValid());
        assertEquals(Collections.singletonList("邮箱不能为空"), r.getErrors());
        assertEquals("", r.getDepartment());
    }

    @Test
    void headerOnlyFileIsAcceptedWithZeroStatistics() {
        ValidationResult result = validator.validate("name,email,department\n");
        assertEquals(0, result.getTotal());
        assertEquals(0, result.getValidCount());
        assertEquals(0, result.getInvalidCount());
        assertTrue(result.getRecords().isEmpty());
    }

    @Test
    void headerOrderIsIrrelevant() {
        String csv = "department,email,name\n研发,zhangsan@example.com,张三\n";
        ValidationResult result = validator.validate(csv);
        ValidationRecord r = result.getRecords().get(0);
        assertTrue(r.isValid());
        assertEquals("张三", r.getName());
        assertEquals("zhangsan@example.com", r.getEmail());
        assertEquals("研发", r.getDepartment());
    }

    @Test
    void missingColumnIsRejected() throws IOException {
        ValidationException e = assertThrows(ValidationException.class,
                () -> validator.validate(TestSamples.bytes("missing-column.csv")));
        assertTrue(e.getMessage().contains("缺少必需列"));
        assertTrue(e.getMessage().contains("department"));
    }

    @Test
    void headerMatchingIsCaseSensitive() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> validator.validate("Name,email,department\n张三,zhangsan@example.com,研发\n"));
        assertTrue(e.getMessage().contains("缺少必需列"));
        assertTrue(e.getMessage().contains("name"));
    }

    @Test
    void emptyAndWhitespaceOnlyFilesAreRejected() {
        // 零字节文件 ⇒ 文件内容为空
        ValidationException empty = assertThrows(ValidationException.class, () -> validator.validate(new byte[0]));
        assertTrue(empty.getMessage().contains("文件内容为空"));

        // 仅有空白字符（有内容但没有表头行）⇒ 提示缺少有效表头，与空文件区分
        ValidationException blank = assertThrows(ValidationException.class,
                () -> validator.validate("  \n \r\n".getBytes(StandardCharsets.UTF_8)));
        assertTrue(blank.getMessage().contains("缺少有效表头"), blank.getMessage());

        ValidationException bomOnly = assertThrows(ValidationException.class,
                () -> validator.validate(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}));
        assertTrue(bomOnly.getMessage().contains("文件内容为空"));
    }

    /** D-01：图片等二进制内容（含 NUL 字节）给出“不是有效文本”的格式提示，而不是编码错误 */
    @Test
    void binaryContentIsRejectedAsNonText() {
        byte[] pngLike = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D};
        ValidationException e = assertThrows(ValidationException.class, () -> validator.validate(pngLike));
        assertTrue(e.getMessage().contains("不是有效的文本"), e.getMessage());
        assertTrue(e.getMessage().contains("CSV"));
        // GBK 等纯文本非 UTF-8 文件不含 NUL，仍按编码错误提示（见 nonUtf8FileIsRejected）
    }

    @Test
    void nonUtf8FileIsRejected() throws IOException {
        ValidationException e = assertThrows(ValidationException.class,
                () -> validator.validate(TestSamples.bytes("gbk-encoding.csv")));
        assertTrue(e.getMessage().contains("UTF-8"));
    }

    @Test
    void unparsableCsvIsRejected() throws IOException {
        ValidationException e = assertThrows(ValidationException.class,
                () -> validator.validate(TestSamples.bytes("unclosed-quote.csv")));
        assertTrue(e.getMessage().contains("解析失败"));
        assertTrue(e.getMessage().contains("引号未闭合"));
    }

    // ---------------------------------------------------------------- 混合样例 & 边界

    @Test
    void mixedIssuesFileProducesExpectedResult() throws IOException {
        ValidationResult result = validator.validate(TestSamples.bytes("mixed-issues.csv"));

        assertEquals(12, result.getTotal());
        assertEquals(5, result.getValidCount());
        assertEquals(7, result.getInvalidCount());

        List<Integer> validRowNos = result.getRecords().stream()
                .filter(ValidationRecord::isValid).map(ValidationRecord::getRowNo).collect(java.util.stream.Collectors.toList());
        assertEquals(Arrays.asList(1, 4, 7, 10, 12), validRowNos);

        // 第 2 条与第 1 条邮箱大小写不同 → 重复
        assertEquals(Collections.singletonList("邮箱与第 1 条记录重复"), result.getRecords().get(1).getErrors());
        // 第 3 条姓名缺失；第 4 条同邮箱仍合格（第 3 条未占用）
        assertEquals(Collections.singletonList("姓名不能为空"), result.getRecords().get(2).getErrors());
        assertTrue(result.getRecords().get(3).isValid());
        // 第 5 条邮箱为空
        assertEquals(Collections.singletonList("邮箱不能为空"), result.getRecords().get(4).getErrors());
        // 第 6 条邮箱格式错误
        assertEquals(Collections.singletonList("邮箱格式不正确"), result.getRecords().get(5).getErrors());
        // 第 8 条 ",, " → 姓名和邮箱都为空的必填错误
        assertEquals(8, result.getRecords().get(7).getRowNo());
        assertEquals(Arrays.asList("姓名不能为空", "邮箱不能为空"), result.getRecords().get(7).getErrors());
        // 第 9 条姓名缺失
        assertEquals(Collections.singletonList("姓名不能为空"), result.getRecords().get(8).getErrors());
        // 第 10 条：引号内逗号的部门 + 邮箱两侧空格被清理，合格
        ValidationRecord r10 = result.getRecords().get(9);
        assertTrue(r10.isValid());
        assertEquals("周九", r10.getName());
        assertEquals("zhoujiu@example.com", r10.getEmail());
        assertEquals("客服,二组", r10.getDepartment());
        // 第 11 条与第 10 条重复
        assertEquals(Collections.singletonList("邮箱与第 10 条记录重复"), result.getRecords().get(10).getErrors());
        // 第 12 条与第 10 条不同的邮箱，合格
        assertTrue(result.getRecords().get(11).isValid());
        assertEquals("客服", result.getRecords().get(11).getDepartment());
    }

    @Test
    void thousandRecordFileIsFullyValidated() throws IOException {
        ValidationResult result = validator.validate(TestSamples.bytes("large-1000.csv"));
        assertEquals(1000, result.getTotal());
        assertEquals(880, result.getValidCount());
        assertEquals(120, result.getInvalidCount());
        assertEquals(result.getTotal(), result.getValidCount() + result.getInvalidCount());
        assertEquals(1000, result.getRecords().get(999).getRowNo());

        // 第 10 条：姓名为空
        assertEquals(Collections.singletonList("姓名不能为空"), result.getRecords().get(9).getErrors());
        // 第 25 条：邮箱与第 24 条重复
        assertEquals(Collections.singletonList("邮箱与第 24 条记录重复"), result.getRecords().get(24).getErrors());
        // 第 50 条：姓名为空（不占用邮箱，也不重复报告重复错误）
        assertEquals(Collections.singletonList("姓名不能为空"), result.getRecords().get(49).getErrors());
    }
}
