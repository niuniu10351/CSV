package com.example.csvvalidator.web;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 容器级错误统一响应，替代 Spring Boot 默认的 BasicErrorController。
 *
 * <p>有些错误不会进入 {@link GlobalExceptionHandler}：例如未知路径（没有匹配的 Controller，由静态资源处理器
 * 调用 sendError 触发错误页转发）、容器层面的 413 等。默认实现会返回 {"timestamp","status","error","path"}，
 * 与本项目约定的 {"message": "..."} 不一致；这里统一成同样的结构，并按状态码给出中文原因。</p>
 *
 * <p>Spring Boot 的 ErrorMvcAutoConfiguration 检测到容器中已有 ErrorController Bean 时会自动让默认实现退避。</p>
 */
@RestController
public class ApiErrorController implements ErrorController {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorController.class);

    /**
     * 处理所有转发到错误页的请求（默认 /error，可通过 server.error.path 修改）。
     * 响应状态码保持容器给出的原始状态码，仅统一响应体结构。
     */
    @RequestMapping("${server.error.path:${error.path:/error}}")
    public ResponseEntity<Map<String, Object>> handleError(HttpServletRequest request) {
        HttpStatus status = resolveStatus(request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE));
        String uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI) == null
                ? null : String.valueOf(request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI));

        String message;
        switch (status) {
            case NOT_FOUND:
                // 未知接口路径 / 不存在的静态资源
                message = "接口或资源不存在" + (uri == null || uri.isEmpty() ? "" : "：" + uri);
                break;
            case METHOD_NOT_ALLOWED:
                message = "不支持的请求方法";
                break;
            case PAYLOAD_TOO_LARGE:
                message = "文件过大，单个文件不能超过 10MB";
                break;
            case BAD_REQUEST:
                message = "请求格式不正确，请检查后重试";
                break;
            case UNSUPPORTED_MEDIA_TYPE:
                message = "不支持的请求内容类型";
                break;
            default:
                message = status.is5xxServerError()
                        ? "服务器内部错误，请稍后重试"
                        : "请求无法完成（HTTP " + status.value() + "）";
        }

        // 4xx 属于预期内的客户端问题：INFO 记录即可；5xx 才用 ERROR 并带堆栈（若容器提供了异常）
        if (status.is5xxServerError()) {
            Object cause = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
            if (cause instanceof Throwable) {
                log.error("容器级错误：status={}，uri={}", status.value(), uri, (Throwable) cause);
            } else {
                log.error("容器级错误：status={}，uri={}", status.value(), uri);
            }
        } else {
            log.info("容器级错误响应：status={}，uri={}，message={}", status.value(), uri, message);
        }

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("message", message);
        return new ResponseEntity<Map<String, Object>>(body, status);
    }

    /**
     * 把容器属性里的状态码（可能是 Integer 或 String）解析为 HttpStatus；
     * 缺失或无法识别时按 500 处理，保证错误响应本身不会再抛异常。
     */
    private static HttpStatus resolveStatus(Object raw) {
        try {
            if (raw instanceof Integer) {
                HttpStatus resolved = HttpStatus.resolve((Integer) raw);
                if (resolved != null) {
                    return resolved;
                }
            } else if (raw instanceof String) {
                HttpStatus resolved = HttpStatus.resolve(Integer.parseInt((String) raw));
                if (resolved != null) {
                    return resolved;
                }
            }
        } catch (NumberFormatException ignored) {
            // 落到默认值 500
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }
}
