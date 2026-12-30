package com.example.csvvalidator.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * D-04 回归：走真实 HTTP（随机端口 + 内嵌 Tomcat），验证“未被 Controller 处理”的错误
 * 也统一返回 {"message": "..."}，而不再出现 Spring 默认的 {"timestamp","status","error","path"}，
 * 也不会把客户端请求错误当作 500。
 *
 * <p>这些路径涉及容器错误页转发（/error）或 Servlet 级异常，MockMvc 不会触发完整错误页流程，
 * 因此单独用 TestRestTemplate + RANDOM_PORT 做端到端断言。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "app.db.path=target/test-db/http-contract-test.db",
        "spring.sql.init.mode=always"
})
class HttpErrorContractTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    /** 统一按 UTF-8 解码响应体（避免 RestTemplate 对无 charset 的 JSON 使用 ISO-8859-1） */
    private JsonNode readJson(ResponseEntity<byte[]> response) throws Exception {
        assertNotNull(response.getBody(), "错误响应应有 JSON 响应体");
        return objectMapper.readTree(new String(response.getBody(), StandardCharsets.UTF_8));
    }

    private void assertUnifiedError(ResponseEntity<byte[]> response, int expectedStatus, String messagePart)
            throws Exception {
        assertEquals(expectedStatus, response.getStatusCodeValue(), "HTTP 状态码不符");
        assertNotNull(response.getHeaders().getContentType());
        assertTrue(response.getHeaders().getContentType().toString().contains("application/json"),
                "错误响应应为 JSON: " + response.getHeaders().getContentType());
        JsonNode body = readJson(response);
        assertNotNull(body.get("message"), "错误响应体应包含 message 字段: " + body.toString());
        assertTrue(body.get("message").asText().contains(messagePart),
                "message 应包含「" + messagePart + "」，实际为: " + body.get("message").asText());
        // 不再暴露 Spring 默认错误结构里的字段
        assertTrue(body.get("status") == null && body.get("error") == null && body.get("path") == null,
                "不应返回 Spring 默认错误结构: " + body.toString());
    }

    @Test
    void unknownApiPathReturns404WithUnifiedMessage() throws Exception {
        ResponseEntity<byte[]> response = restTemplate.getForEntity("/api/not-exists", byte[].class);
        assertUnifiedError(response, 404, "接口或资源不存在");
        assertTrue(new String(response.getBody(), StandardCharsets.UTF_8).contains("/api/not-exists"));
    }

    @Test
    void unsupportedMethodReturns405WithUnifiedMessage() throws Exception {
        ResponseEntity<byte[]> response = restTemplate.postForEntity("/api/history", null, byte[].class);
        assertUnifiedError(response, 405, "不支持的请求方法");
        assertTrue(new String(response.getBody(), StandardCharsets.UTF_8).contains("GET"));
    }

    @Test
    void unsupportedMediaTypeReturns415WithUnifiedMessage() throws Exception {
        // 给上传接口发 JSON 而不是 multipart/form-data（接口通过 consumes 限定为 multipart/form-data）
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> entity = new HttpEntity<String>("{\"file\":\"x\"}", headers);
        ResponseEntity<byte[]> response = restTemplate.postForEntity("/api/uploads", entity, byte[].class);
        assertUnifiedError(response, 415, "不支持的请求内容类型");
    }

    @Test
    void unknownHistoryIdReturns404WithUnifiedMessage() throws Exception {
        ResponseEntity<byte[]> response = restTemplate.getForEntity("/api/history/999999", byte[].class);
        assertUnifiedError(response, 404, "记录不存在或已被清理");
    }

    @Test
    void nonNumericHistoryIdReturns400WithUnifiedMessage() throws Exception {
        ResponseEntity<byte[]> response = restTemplate.getForEntity("/api/history/abc", byte[].class);
        assertUnifiedError(response, 400, "请求参数格式不正确：id");
    }
}
