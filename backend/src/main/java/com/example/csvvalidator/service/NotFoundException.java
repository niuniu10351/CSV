package com.example.csvvalidator.service;

/**
 * 请求的资源（历史记录）不存在。
 */
public class NotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public NotFoundException(String message) {
        super(message);
    }
}
