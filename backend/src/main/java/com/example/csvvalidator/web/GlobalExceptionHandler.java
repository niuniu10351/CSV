package com.example.csvvalidator.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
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
 * <p>错误分级约定：客户端请求问题（参数不合法、方法不支持、媒体类型不支持、资源不存在等）分别返回对应的
 * 4xx 状态码并以 WARN 记录原因；只有真正未预料到的异常才返回 500 并打印完整堆栈（ERROR）。
 * 未被 Controller 处理的容器级错误（如未知路径 404）由 {@link ApiErrorController} 按同样的结构输出。</p>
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

    /** 缺少必需的查询/表单参数 → 400 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParameter(MissingServletRequestParameterException e) {
        log.warn("缺少请求参数（400）：{}", e.getParameterName());
        return body(HttpStatus.BAD_REQUEST, "缺少必需的请求参数：" + e.getParameterName());
    }

    /**
     * 请求方法不支持（如对只支持 GET 的 /api/history 发 POST）→ 405。
     * 修复前这类异常会被兜底的 Exception 处理器吞成 500，调用方无法区分客户端与服务端错误。
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        StringBuilder message = new StringBuilder("不支持的请求方法：").append(e.getMethod());
        if (e.getSupportedHttpMethods() != null && !e.getSupportedHttpMethods().isEmpty()) {
            List<String> supported = new ArrayList<String>();
            for (HttpMethod method : e.getSupportedHttpMethods()) {
                supported.add(method.name());
            }
            message.append("，该接口仅支持 ").append(String.join("、", supported));
        }
        log.warn("请求方法不支持（405）：{}", message);
        return body(HttpStatus.METHOD_NOT_ALLOWED, message.toString());
    }

    /** 请求内容类型不支持（如上传接口收到 application/json）→ 415 */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException e) {
        log.warn("请求内容类型不支持（415）：{}", e.getContentType());
        return body(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "不支持的请求内容类型：" + e.getContentType() + "，上传文件请使用 multipart/form-data");
    }

    /** 客户端 Accept 头无法满足（如只接受 XML）→ 406 */
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<Map<String, Object>> handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException e) {
        log.warn("无法满足 Accept 请求头（406）：{}", e.getMessage());
        return body(HttpStatus.NOT_ACCEPTABLE, "无法提供客户端可接受的响应格式，请使用 application/json");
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
