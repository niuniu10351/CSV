package com.example.csvvalidator.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.csvvalidator.service.HistoryDetail;
import com.example.csvvalidator.service.HistoryService;
import com.example.csvvalidator.service.HistorySummary;
import com.example.csvvalidator.validation.ValidationException;

/**
 * 上传校验、历史记录与结果下载接口。
 */
@RestController
@RequestMapping("/api")
public class HistoryController {

    private final HistoryService historyService;

    public HistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    /**
     * 上传 CSV 并校验。成功返回 201 + 历史详情；失败返回 4xx + {"message": "..."}，且不会生成历史记录。
     */
    @PostMapping("/uploads")
    public ResponseEntity<HistoryDetail> upload(@RequestParam(value = "file", required = false) MultipartFile file)
            throws IOException {
        if (file == null) {
            throw new ValidationException("请选择要上传的 CSV 文件");
        }
        byte[] content = file.getBytes();
        if (content.length == 0) {
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }
        HistoryDetail detail = historyService.validateAndSave(file.getOriginalFilename(), content);
        return ResponseEntity.status(HttpStatus.CREATED).body(detail);
    }

    /** 历史列表，按时间倒序 */
    @GetMapping("/history")
    public List<HistorySummary> history() {
        return historyService.listHistory();
    }

    /** 历史详情（含逐条校验明细） */
    @GetMapping("/history/{id}")
    public HistoryDetail detail(@PathVariable("id") long id) {
        return historyService.getDetail(id);
    }

    /**
     * 下载结果：type = valid → valid.csv；type = invalid → invalid.csv。
     */
    @GetMapping("/history/{id}/download/{type}")
    public ResponseEntity<byte[]> download(@PathVariable("id") long id, @PathVariable("type") String type) {
        String csv;
        String filename;
        if ("valid".equals(type)) {
            csv = historyService.exportValidCsv(id);
            filename = "valid.csv";
        } else if ("invalid".equals(type)) {
            csv = historyService.exportInvalidCsv(id);
            filename = "invalid.csv";
        } else {
            throw new ValidationException("不支持的下载类型：" + type + "（仅支持 valid 或 invalid）");
        }
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
        headers.setContentLength(body.length);
        return new ResponseEntity<byte[]>(body, headers, HttpStatus.OK);
    }
}
