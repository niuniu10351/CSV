package com.example.csvvalidator.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * 对外 REST 接口：上传校验、历史列表/详情、结果下载。
 *
 * <p>控制器只负责参数接收与响应封装，业务规则全部在 {@link HistoryService} / 校验核心中；
 * 日志记录请求入口与结果（文件名、大小、历史 id、条数、字节数），便于按一次上传串起完整链路。</p>
 */
@RestController
@RequestMapping("/api")
public class HistoryController {

    private static final Logger log = LoggerFactory.getLogger(HistoryController.class);

    private final HistoryService historyService;

    public HistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    /**
     * 上传 CSV 并校验。成功返回 201 + 历史详情；失败返回 4xx + {"message": "..."}，且不会生成历史记录。
     *
     * <p>consumes 限定为 multipart/form-data：非 multipart 请求（如 application/json）会直接得到
     * 405/415 级别的客户端错误（415 不支持的请求内容类型），而不是模糊的“没有文件”。</p>
     */
    @PostMapping(value = "/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<HistoryDetail> upload(@RequestParam(value = "file", required = false) MultipartFile file)
            throws IOException {
        // 没有带 file 字段（或 multipart 里没有文件）时，给出与前端一致的友好提示
        if (file == null) {
            log.warn("上传请求缺少文件字段 file");
            throw new ValidationException("请选择要上传的 CSV 文件");
        }
        // 仅接受 .csv 扩展名（忽略大小写）：页面 accept 只能约束选择框，拖拽上传与直接调接口绕过了前端限制，需要后端兜底
        if (!isCsvFilename(file.getOriginalFilename())) {
            String displayName = file.getOriginalFilename() == null || file.getOriginalFilename().trim().isEmpty()
                    ? "未命名文件" : file.getOriginalFilename().trim();
            log.warn("上传被拒绝：文件类型不支持，filename={}，contentType={}", file.getOriginalFilename(), file.getContentType());
            throw new ValidationException("仅支持上传 .csv 文件，当前文件为「" + displayName + "」，请将文件另存为 .csv 后重试");
        }
        // 先把文件读进内存（文件本身 10MB 上限由 multipart 配置兜底），再交给业务层校验
        byte[] content = file.getBytes();
        log.info("收到上传请求：filename={}，contentType={}，大小={} 字节",
                file.getOriginalFilename(), file.getContentType(), content.length);
        if (content.length == 0) {
            log.warn("上传文件为空：filename={}", file.getOriginalFilename());
            throw new ValidationException("文件内容为空，请上传包含表头和数据的 CSV 文件");
        }

        // 校验 + 落库在同一个事务内完成；任何失败都会抛异常，由 GlobalExceptionHandler 统一转成 4xx
        HistoryDetail detail = historyService.validateAndSave(file.getOriginalFilename(), content);
        log.info("上传处理成功：历史 id={}，文件名={}，总记录={}，合格={}，不合格={}",
                detail.getId(), detail.getFilename(), detail.getTotal(), detail.getValidCount(), detail.getInvalidCount());
        return ResponseEntity.status(HttpStatus.CREATED).body(detail);
    }

    /** 历史列表，按时间倒序 */
    @GetMapping("/history")
    public List<HistorySummary> history() {
        List<HistorySummary> list = historyService.listHistory();
        log.info("查询历史列表：返回 {} 条", list.size());
        return list;
    }

    /** 历史详情（含逐条校验明细） */
    @GetMapping("/history/{id}")
    public HistoryDetail detail(@PathVariable("id") long id) {
        log.info("查询历史详情：id={}", id);
        HistoryDetail detail = historyService.getDetail(id);
        log.info("历史详情返回：id={}，文件名={}，明细 {} 条", id, detail.getFilename(), detail.getRecords().size());
        return detail;
    }

    /**
     * 下载结果：type = valid → valid.csv；type = invalid → invalid.csv。
     * CSV 由历史明细实时生成，因此本接口对“刚上传的结果”和“历史记录”同样可用。
     */
    @GetMapping("/history/{id}/download/{type}")
    public ResponseEntity<byte[]> download(@PathVariable("id") long id, @PathVariable("type") String type) {
        log.info("收到下载请求：历史 id={}，类型={}", id, type);
        String csv;
        String filename;
        if ("valid".equals(type)) {
            csv = historyService.exportValidCsv(id);
            filename = "valid.csv";
        } else if ("invalid".equals(type)) {
            csv = historyService.exportInvalidCsv(id);
            filename = "invalid.csv";
        } else {
            log.warn("下载请求类型非法：历史 id={}，类型={}", id, type);
            throw new ValidationException("不支持的下载类型：" + type + "（仅支持 valid 或 invalid）");
        }

        // 统一输出 UTF-8 无 BOM 的 CSV，并带上 attachment 让浏览器按 filename 直接下载
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
        headers.setContentLength(body.length);
        log.info("下载响应已生成：历史 id={}，filename={}，{} 字节", id, filename, body.length);
        return new ResponseEntity<byte[]>(body, headers, HttpStatus.OK);
    }

    /**
     * 判断上传文件名是否为 .csv（忽略大小写）。
     * 取最后一段文件名后比较扩展名，文件名不足 5 个字符（如 “.csv”）或为 null 时一律拒绝。
     */
    private static boolean isCsvFilename(String filename) {
        if (filename == null) {
            return false;
        }
        String name = filename.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        return name.length() > 4 && name.toLowerCase(Locale.ROOT).endsWith(".csv");
    }
}
