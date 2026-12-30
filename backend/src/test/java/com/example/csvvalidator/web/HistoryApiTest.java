package com.example.csvvalidator.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.example.csvvalidator.TestSamples;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 主要接口的集成测试：真实 Spring 上下文 + 真实 SQLite 文件数据库 + MockMvc。
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.db.path=target/test-db/api-test.db",
        "spring.sql.init.mode=always"
})
class HistoryApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void cleanDatabase() {
        jdbc.update("DELETE FROM validation_record");
        jdbc.update("DELETE FROM upload_history");
    }

    private MvcResult upload(String filename, byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", filename, "text/csv", content);
        return mockMvc.perform(multipart("/api/uploads").file(file)).andReturn();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private JsonNode uploadOk(String filename, byte[] content) throws Exception {
        MvcResult result = upload(filename, content);
        assertEquals(201, result.getResponse().getStatus(),
                "上传应成功，实际响应: " + new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));
        return json(result);
    }

    private JsonNode historyList() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/history")).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        return json(result);
    }

    private String downloadText(long id, String type) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/history/" + id + "/download/" + type)).andReturn();
        assertEquals(200, result.getResponse().getStatus(), "下载应成功: " + type);
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    // ---------------------------------------------------------------- 上传与统计

    @Test
    void uploadSampleReturnsStatisticsAndRecordDetails() throws Exception {
        JsonNode body = uploadOk("sample.csv", TestSamples.bytes("sample.csv"));

        assertTrue(body.get("id").asLong() > 0);
        assertEquals("sample.csv", body.get("filename").asText());
        assertFalse(body.get("uploadedAt").asText().isEmpty());
        assertEquals(6, body.get("total").asInt());
        assertEquals(3, body.get("validCount").asInt());
        assertEquals(3, body.get("invalidCount").asInt());
        assertEquals(body.get("total").asInt(), body.get("validCount").asInt() + body.get("invalidCount").asInt());

        JsonNode records = body.get("records");
        assertEquals(6, records.size());

        JsonNode first = records.get(0);
        assertEquals(1, first.get("rowNo").asInt());
        assertEquals("张三", first.get("name").asText());
        assertEquals("zhangsan@example.com", first.get("email").asText());
        assertEquals("研发", first.get("department").asText());
        assertTrue(first.get("valid").asBoolean());
        assertEquals(0, first.get("errors").size());

        JsonNode third = records.get(2);
        assertEquals(3, third.get("rowNo").asInt());
        assertEquals("ZHANGSAN@example.com", third.get("email").asText());
        assertFalse(third.get("valid").asBoolean());
        assertEquals("邮箱与第 1 条记录重复", third.get("errors").get(0).asText());

        JsonNode fourth = records.get(3);
        assertFalse(fourth.get("valid").asBoolean());
        assertEquals("姓名不能为空", fourth.get("errors").get(0).asText());

        JsonNode fifth = records.get(4);
        assertFalse(fifth.get("valid").asBoolean());
        assertEquals("邮箱格式不正确", fifth.get("errors").get(0).asText());

        JsonNode sixth = records.get(5);
        assertTrue(sixth.get("valid").asBoolean());
        assertEquals("孙七,实习", sixth.get("name").asText());
    }

    @Test
    void uploadMixedIssuesFileReturnsAllErrors() throws Exception {
        JsonNode body = uploadOk("mixed-issues.csv", TestSamples.bytes("mixed-issues.csv"));
        assertEquals(12, body.get("total").asInt());
        assertEquals(5, body.get("validCount").asInt());
        assertEquals(7, body.get("invalidCount").asInt());

        JsonNode records = body.get("records");
        // 第 8 条 ",, " 同时有姓名与邮箱必填错误
        JsonNode row8 = records.get(7);
        assertEquals(8, row8.get("rowNo").asInt());
        assertEquals(2, row8.get("errors").size());
        assertEquals("姓名不能为空", row8.get("errors").get(0).asText());
        assertEquals("邮箱不能为空", row8.get("errors").get(1).asText());
        // 第 11 条 → 与第 10 条重复
        JsonNode row11 = records.get(10);
        assertEquals("邮箱与第 10 条记录重复", row11.get("errors").get(0).asText());
        // 第 10 条保留引号内的部门与清理后的邮箱
        JsonNode row10 = records.get(9);
        assertTrue(row10.get("valid").asBoolean());
        assertEquals("客服,二组", row10.get("department").asText());
        assertEquals("zhoujiu@example.com", row10.get("email").asText());
    }

    @Test
    void uploadWithBomAndChineseFilenameWorks() throws Exception {
        JsonNode body = uploadOk("人员名单-带BOM.csv", TestSamples.bytes("with-bom.csv"));
        assertEquals("人员名单-带BOM.csv", body.get("filename").asText());
        assertEquals(6, body.get("total").asInt());
        assertEquals(3, body.get("validCount").asInt());
        assertEquals(3, body.get("invalidCount").asInt());
    }

    @Test
    void headerOnlyFileIsAcceptedWithZeroStatisticsAndHeaderOnlyDownloads() throws Exception {
        JsonNode body = uploadOk("only-header.csv", TestSamples.bytes("only-header.csv"));
        long id = body.get("id").asLong();
        assertEquals(0, body.get("total").asInt());
        assertEquals(0, body.get("validCount").asInt());
        assertEquals(0, body.get("invalidCount").asInt());
        assertEquals(0, body.get("records").size());

        assertEquals("name,email,department\n", downloadText(id, "valid"));
        assertEquals("row_no,name,email,department,errors\n", downloadText(id, "invalid"));
    }

    @Test
    void thousandRecordFileIsAccepted() throws Exception {
        JsonNode body = uploadOk("large-1000.csv", TestSamples.bytes("large-1000.csv"));
        long id = body.get("id").asLong();
        assertEquals(1000, body.get("total").asInt());
        assertEquals(880, body.get("validCount").asInt());
        assertEquals(120, body.get("invalidCount").asInt());

        String valid = downloadText(id, "valid");
        String invalid = downloadText(id, "invalid");
        // 表头 + 880 条 / 表头 + 120 条
        assertEquals(881, valid.split("\n").length);
        assertEquals(121, invalid.split("\n").length);
    }

    // ---------------------------------------------------------------- 异常处理

    @Test
    void invalidUploadsReturn400WithReadableMessageAndCreateNoHistory() throws Exception {
        assertUploadFails("empty.csv", TestSamples.bytes("empty.csv"), "文件内容为空");
        assertUploadFails("missing-column.csv", TestSamples.bytes("missing-column.csv"), "缺少必需列");
        assertUploadFails("unclosed-quote.csv", TestSamples.bytes("unclosed-quote.csv"), "解析失败");
        assertUploadFails("gbk-encoding.csv", TestSamples.bytes("gbk-encoding.csv"), "UTF-8");

        assertEquals(0, historyList().size(), "失败的上传不应生成历史记录");
    }

    private void assertUploadFails(String filename, byte[] content, String expectedMessagePart) throws Exception {
        MvcResult result = upload(filename, content);
        assertEquals(400, result.getResponse().getStatus(), filename + " 应返回 400");
        JsonNode body = json(result);
        assertNotNull(body.get("message"));
        assertTrue(body.get("message").asText().contains(expectedMessagePart),
                filename + " 的错误提示应包含「" + expectedMessagePart + "」，实际为: " + body.get("message").asText());
    }

    /** D-01：非 .csv 扩展名的文件一律拒绝（内容合法也不行），且不写入历史 */
    @Test
    void nonCsvFileIsRejectedAndCreatesNoHistory() throws Exception {
        byte[] validCsv = "name,email,department\n张三,zhangsan@example.com,研发\n".getBytes(StandardCharsets.UTF_8);
        assertUploadFails("名单.txt", validCsv, "仅支持上传 .csv 文件");

        byte[] pngLike = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D};
        assertUploadFails("photo.png", pngLike, "仅支持上传 .csv 文件");

        assertEquals(0, historyList().size(), "被拒绝的非 CSV 文件不应生成历史记录");
    }

    /** D-01：扩展名大小写不敏感，.CSV 可以正常上传 */
    @Test
    void csvExtensionIsCaseInsensitive() throws Exception {
        JsonNode upper = uploadOk("名单.CSV", TestSamples.bytes("sample.csv"));
        assertEquals("名单.CSV", upper.get("filename").asText());
        assertEquals(6, upper.get("total").asInt());
        assertEquals(3, upper.get("validCount").asInt());

        JsonNode mixed = uploadOk("Sample.Csv", TestSamples.bytes("sample.csv"));
        assertEquals(6, mixed.get("total").asInt());
    }

    /** D-01：扩展名是 .csv 但内容是二进制（图片）时，提示“不是有效的文本”而不是编码错误 */
    @Test
    void binaryContentWithCsvExtensionIsRejectedAsNonText() throws Exception {
        byte[] pngLike = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D};
        assertUploadFails("fake.csv", pngLike, "不是有效的文本");
        assertEquals(0, historyList().size());
    }

    /** D-05：引号前后多出空格的数据行可以正常校验（不再整份文件失败） */
    @Test
    void quotedValuesWithSurroundingSpacesAreAcceptedThroughApi() throws Exception {
        String csv = "name,email,department\n \"孙七,实习\" ,sunqi@example.com,研发\n\"张三\" ,zhangsan@example.com,测试\n";
        JsonNode body = uploadOk("spaced-quotes.csv", csv.getBytes(StandardCharsets.UTF_8));
        assertEquals(2, body.get("total").asInt());
        assertEquals(2, body.get("validCount").asInt());
        assertEquals("孙七,实习", body.get("records").get(0).get("name").asText());
        assertEquals("张三", body.get("records").get(1).get("name").asText());
    }

    /** D-04：对只支持 GET 的接口发 POST 应返回 405 且错误体为 {"message": ...}，而不是 500 */
    @Test
    void unsupportedMethodReturns405WithUnifiedBody() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/history")).andReturn();
        assertEquals(405, result.getResponse().getStatus());
        JsonNode body = json(result);
        assertNotNull(body.get("message"));
        assertTrue(body.get("message").asText().contains("不支持的请求方法"), body.get("message").asText());
        assertTrue(body.get("message").asText().contains("GET"), body.get("message").asText());
    }

    @Test
    void uploadWithoutFilePartReturns400() throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/uploads")).andReturn();
        assertEquals(400, result.getResponse().getStatus());
        assertEquals("请选择要上传的 CSV 文件", json(result).get("message").asText());
    }

    @Test
    void unknownHistoryAndUnknownDownloadTypeReturnErrors() throws Exception {
        MvcResult notFound = mockMvc.perform(get("/api/history/999999")).andReturn();
        assertEquals(404, notFound.getResponse().getStatus());
        assertTrue(json(notFound).get("message").asText().contains("未找到"));
        assertTrue(json(notFound).get("message").asText().contains("记录不存在或已被清理"));

        MvcResult badDownload = mockMvc.perform(get("/api/history/999999/download/other")).andReturn();
        assertEquals(400, badDownload.getResponse().getStatus());
        assertTrue(json(badDownload).get("message").asText().contains("不支持的下载类型"));
    }

    // ---------------------------------------------------------------- 历史列表 / 详情 / 下载

    @Test
    void historyListIsNewestFirstAndCarriesStatistics() throws Exception {
        JsonNode first = uploadOk("sample.csv", TestSamples.bytes("sample.csv"));
        JsonNode second = uploadOk("mixed-issues.csv", TestSamples.bytes("mixed-issues.csv"));

        JsonNode list = historyList();
        assertEquals(2, list.size());
        assertEquals(second.get("id").asLong(), list.get(0).get("id").asLong());
        assertEquals("mixed-issues.csv", list.get(0).get("filename").asText());
        assertEquals(12, list.get(0).get("total").asInt());
        assertEquals(5, list.get(0).get("validCount").asInt());
        assertEquals(7, list.get(0).get("invalidCount").asInt());
        assertEquals(first.get("id").asLong(), list.get(1).get("id").asLong());
        assertEquals("sample.csv", list.get(1).get("filename").asText());
        assertEquals(6, list.get(1).get("total").asInt());
    }

    @Test
    void historyDetailMatchesUploadResult() throws Exception {
        JsonNode uploaded = uploadOk("sample.csv", TestSamples.bytes("sample.csv"));
        long id = uploaded.get("id").asLong();

        MvcResult result = mockMvc.perform(get("/api/history/" + id)).andReturn();
        assertEquals(200, result.getResponse().getStatus());
        JsonNode detail = json(result);
        assertEquals(id, detail.get("id").asLong());
        assertEquals("sample.csv", detail.get("filename").asText());
        assertEquals(6, detail.get("total").asInt());
        assertEquals(6, detail.get("records").size());
        assertEquals("邮箱与第 1 条记录重复", detail.get("records").get(2).get("errors").get(0).asText());
        assertEquals("孙七,实习", detail.get("records").get(5).get("name").asText());
    }

    @Test
    void downloadsReturnCsvWithHeaderAndExpectedContent() throws Exception {
        JsonNode uploaded = uploadOk("sample.csv", TestSamples.bytes("sample.csv"));
        long id = uploaded.get("id").asLong();

        MvcResult validResult = mockMvc.perform(get("/api/history/" + id + "/download/valid")).andReturn();
        assertEquals(200, validResult.getResponse().getStatus());
        assertTrue(validResult.getResponse().getContentType().contains("text/csv"));
        assertTrue(validResult.getResponse().getContentType().contains("UTF-8"));
        assertTrue(validResult.getResponse().getHeader("Content-Disposition").contains("valid.csv"));

        String expectedValid = "name,email,department\n"
                + "张三,zhangsan@example.com,研发\n"
                + "李四,lisi@example.com,测试\n"
                + "\"孙七,实习\",sunqi@example.com,研发\n";
        assertEquals(expectedValid, new String(validResult.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));

        MvcResult invalidResult = mockMvc.perform(get("/api/history/" + id + "/download/invalid")).andReturn();
        assertEquals(200, invalidResult.getResponse().getStatus());
        assertTrue(invalidResult.getResponse().getHeader("Content-Disposition").contains("invalid.csv"));

        String expectedInvalid = "row_no,name,email,department,errors\n"
                + "3,王五,ZHANGSAN@example.com,运营,邮箱与第 1 条记录重复\n"
                + "4,,empty@example.com,研发,姓名不能为空\n"
                + "5,赵六,invalid-email,财务,邮箱格式不正确\n";
        assertEquals(expectedInvalid, new String(invalidResult.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8));
    }

    @Test
    void invalidDownloadContainsAllReasonsForMultiErrorRecord() throws Exception {
        JsonNode uploaded = uploadOk("mixed-issues.csv", TestSamples.bytes("mixed-issues.csv"));
        long id = uploaded.get("id").asLong();
        String invalid = downloadText(id, "invalid");
        List<String> lines = new ArrayList<String>();
        for (String line : invalid.split("\n")) {
            lines.add(line);
        }
        // 表头 + 7 条不合格记录
        assertEquals(8, lines.size());
        assertTrue(lines.contains("8,,,,姓名不能为空; 邮箱不能为空"));
        assertTrue(lines.contains("2,李四,ZHANGSAN@example.com,运营,邮箱与第 1 条记录重复"));
        assertTrue(lines.contains("11,吴十,zhoujiu@example.com,客服,邮箱与第 10 条记录重复"));
    }
}
