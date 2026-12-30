package com.example.csvvalidator.validation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 单条人员记录的校验结果。字段均为清理（去除首尾空白）后的内容。
 */
public class ValidationRecord {

    /** 记录序号，从表头后的第一条非空数据记录开始，记为 1 */
    private int rowNo;
    private String name;
    private String email;
    private String department;
    private boolean valid;
    private List<String> errors;

    public ValidationRecord() {
        this.errors = new ArrayList<String>();
    }

    public ValidationRecord(int rowNo, String name, String email, String department, List<String> errors) {
        this.rowNo = rowNo;
        this.name = name;
        this.email = email;
        this.department = department;
        this.errors = errors == null ? new ArrayList<String>() : new ArrayList<String>(errors);
        this.valid = this.errors.isEmpty();
    }

    public int getRowNo() {
        return rowNo;
    }

    public void setRowNo(int rowNo) {
        this.rowNo = rowNo;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String department) {
        this.department = department;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public List<String> getErrors() {
        return Collections.unmodifiableList(errors);
    }

    public void setErrors(List<String> errors) {
        this.errors = errors == null ? new ArrayList<String>() : new ArrayList<String>(errors);
    }
}
