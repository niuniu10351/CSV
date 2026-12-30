package com.example.csvvalidator.validation;

/**
 * 文件级别的校验失败（空文件、缺少必需列、编码非法等），消息直接面向最终用户。
 */
public class ValidationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}
