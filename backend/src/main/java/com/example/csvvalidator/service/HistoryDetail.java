package com.example.csvvalidator.service;

import java.util.ArrayList;
import java.util.List;

import com.example.csvvalidator.validation.ValidationRecord;

/**
 * 历史记录详情：统计信息 + 每条记录的校验明细。
 */
public class HistoryDetail extends HistorySummary {

    private List<ValidationRecord> records = new ArrayList<ValidationRecord>();

    public List<ValidationRecord> getRecords() {
        return records;
    }

    public void setRecords(List<ValidationRecord> records) {
        this.records = records == null ? new ArrayList<ValidationRecord>() : records;
    }
}
