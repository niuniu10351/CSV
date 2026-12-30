package com.example.csvvalidator.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import com.example.csvvalidator.service.NotFoundException;
import com.example.csvvalidator.validation.ValidationException;

/**
 * 统一异常响应：{"message": "用户可读的错误说明"}。
 *
 * <p>业务预期内的失败（校验不通过、找不到记录、上传格式问题）统一返回 4xx 并以 WARN 记录原因；
 * 只有真正未预料到的异常才返回 500 并打印完整堆栈（ERROR）。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 文件级校验失败 / 参数不合法 → 400 */
    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(ValidationException e) {
        log.warn("请求被拒绝（400）：{}", e.getMessage());
        return body(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** 历史记录不存在 → 404 */
    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(NotFoundException e) {
        log.warn("资源不存在（404）：{}", e.getMessage());
        return body(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** multipart 解析失败或没有文件字段 → 400；文件超过大小限制也走这里 */
    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    public ResponseEntity<Map<String, Object>> handleMultipart(Exception e) {
        if (e instanceof MaxUploadSizeExceededException) {
            log.warn("上传被拒绝（400）：文件超过大小限制");
            return body(HttpStatus.BAD_REQUEST, "文件过大，单个文件不能超过 10MB");
        }
        log.warn("上传请求解析失败（400）：{}", e.getMessage());
        return body(HttpStatus.BAD_REQUEST, "上传失败：请求中没有找到文件，请重新选择 CSV 文件后再试");
    }

    /** 路径/查询参数类型不匹配（如历史 id 不是数字） → 400 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("请求参数格式不正确（400）：参数={}，值={}", e.getName(), e.getValue());
        return body(HttpStatus.BAD_REQUEST, "请求参数格式不正确：" + e.getName());
    }

    /** 兜底：未预料到的服务端异常 → 500，并记录完整堆栈便于排查 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception e) {
        log.error("未处理的服务端异常", e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误，请稍后重试");
    }

    /** 统一响应体：只暴露 message 字段，不泄露内部细节 */
    private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String message) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }
}
