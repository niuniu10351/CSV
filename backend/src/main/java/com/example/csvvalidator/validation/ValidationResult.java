package com.example.csvvalidator.validation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 整份文件的校验结果，保证 total == validCount + invalidCount。
 */
public class ValidationResult {

    private int total;
    private int validCount;
    private int invalidCount;
    private List<ValidationRecord> records = new ArrayList<ValidationRecord>();

    public ValidationResult() {
    }

    public ValidationResult(List<ValidationRecord> records) {
        this.records = new ArrayList<ValidationRecord>(records);
        int valid = 0;
        for (ValidationRecord record : records) {
            if (record.isValid()) {
                valid++;
            }
        }
        this.total = records.size();
        this.validCount = valid;
        this.invalidCount = this.total - valid;
    }

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public int getValidCount() {
        return validCount;
    }

    public void setValidCount(int validCount) {
        this.validCount = validCount;
    }

    public int getInvalidCount() {
        return invalidCount;
    }

    public void setInvalidCount(int invalidCount) {
        this.invalidCount = invalidCount;
    }

    public List<ValidationRecord> getRecords() {
        return Collections.unmodifiableList(records);
    }

    public void setRecords(List<ValidationRecord> records) {
        this.records = records == null ? new ArrayList<ValidationRecord>() : new ArrayList<ValidationRecord>(records);
    }
}
