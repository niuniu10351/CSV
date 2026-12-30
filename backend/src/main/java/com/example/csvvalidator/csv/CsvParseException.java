package com.example.csvvalidator.csv;

/**
 * CSV 语法错误（引号未闭合、多余引号等），消息直接面向最终用户。
 */
public class CsvParseException extends Exception {

    private static final long serialVersionUID = 1L;

    public CsvParseException(String message) {
        super(message);
    }
}
