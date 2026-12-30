package com.example.csvvalidator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import com.example.csvvalidator.service.HistoryDetail;
import com.example.csvvalidator.service.HistoryService;
import com.example.csvvalidator.service.HistorySummary;

/**
 * 模拟服务重启：写入历史后关闭整个 Spring 上下文，再用同一个 SQLite 文件启动一个全新的上下文，
 * 验证历史列表、详情与下载结果仍然可用。
 */
class RestartPersistenceTest {

    @Test
    void historySurvivesFullContextRestart() throws Exception {
        Path dbFile = Paths.get("target", "test-db", "restart-test.db").toAbsolutePath();
        Files.createDirectories(dbFile.getParent());
        Files.deleteIfExists(dbFile);

        byte[] sample = TestSamples.bytes("sample.csv");
        long savedId;
        String savedUploadedAt;

        ConfigurableApplicationContext first = startContext(dbFile);
        try {
            HistoryDetail saved = first.getBean(HistoryService.class).validateAndSave("sample.csv", sample);
            savedId = saved.getId();
            savedUploadedAt = saved.getUploadedAt();
            assertTrue(savedId > 0);
        } finally {
            first.close();
        }

        assertTrue(Files.exists(dbFile), "SQLite 数据文件应已落盘");

        ConfigurableApplicationContext second = startContext(dbFile);
        try {
            HistoryService history = second.getBean(HistoryService.class);

            List<HistorySummary> list = history.listHistory();
            assertEquals(1, list.size());
            HistorySummary summary = list.get(0);
            assertEquals(savedId, summary.getId());
            assertEquals("sample.csv", summary.getFilename());
            assertEquals(savedUploadedAt, summary.getUploadedAt());
            assertEquals(6, summary.getTotal());
            assertEquals(3, summary.getValidCount());
            assertEquals(3, summary.getInvalidCount());

            HistoryDetail detail = history.getDetail(savedId);
            assertEquals(6, detail.getRecords().size());
            assertEquals("孙七,实习", detail.getRecords().get(5).getName());
            assertEquals("邮箱与第 1 条记录重复", detail.getRecords().get(2).getErrors().get(0));
            assertFalse(detail.getRecords().get(2).isValid());

            String validCsv = history.exportValidCsv(savedId);
            assertTrue(validCsv.startsWith("name,email,department\n"));
            assertTrue(validCsv.contains("\"孙七,实习\",sunqi@example.com,研发\n"));

            String invalidCsv = history.exportInvalidCsv(savedId);
            assertTrue(invalidCsv.startsWith("row_no,name,email,department,errors\n"));
            assertTrue(invalidCsv.contains("3,王五,ZHANGSAN@example.com,运营,邮箱与第 1 条记录重复\n"));
        } finally {
            second.close();
        }
    }

    private static ConfigurableApplicationContext startContext(Path dbFile) {
        // 通过命令行参数传入，优先级高于 application.yml 中的默认值
        return new SpringApplicationBuilder(CsvValidatorApplication.class)
                .web(WebApplicationType.NONE)
                .run("--app.db.path=" + dbFile,
                        "--spring.main.banner-mode=off",
                        "--logging.level.root=WARN");
    }
}
