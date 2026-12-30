package com.example.csvvalidator.service;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.csvvalidator.csv.CsvWriter;
import com.example.csvvalidator.validation.RosterValidator;
import com.example.csvvalidator.validation.ValidationRecord;
import com.example.csvvalidator.validation.ValidationResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 业务编排层：调用 {@link RosterValidator} 完成校验，再把“校验通过”的结果持久化到 SQLite，
 * 并基于历史明细重新生成 valid.csv / invalid.csv。
 *
 * <p>所有日志只记录文件名、大小、条数、历史 id 等元数据，不打印姓名、邮箱等个人数据。</p>
 */
@Service
public class HistoryService {

    private static final Logger log = LoggerFactory.getLogger(HistoryService.class);

    /** errors 列在库中以 JSON 字符串数组存储，这里声明泛型以便 Jackson 反序列化 */
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<List<String>>() {
    };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final RosterValidator validator;

    public HistoryService(JdbcTemplate jdbc, ObjectMapper objectMapper, RosterValidator validator) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.validator = validator;
    }

    /**
     * 校验并保存一次成功的上传。
     *
     * <p>校验在内存中全部完成后才写库，整个写库过程在一个事务里；校验失败时抛出
     * {@link com.example.csvvalidator.validation.ValidationException}，不会写入任何历史记录。</p>
     */
    @Transactional
    public HistoryDetail validateAndSave(String filename, byte[] content) {
        final String safeName = sanitizeFilename(filename);
        log.info("处理上传：原始文件名={}，入库文件名={}，大小={} 字节", filename, safeName, content.length);

        // 1. 校验（失败直接抛出，由全局异常处理器转成 400，不会走到写库逻辑）
        final ValidationResult result = validator.validate(content);
        log.info("校验通过，准备写入历史：文件名={}，总记录={}，合格={}，不合格={}",
                safeName, result.getTotal(), result.getValidCount(), result.getInvalidCount());

        // 2. 写入历史主表。uploadedAt 截断到毫秒，保证 ISO-8601 字符串长度稳定
        final String uploadedAt = OffsetDateTime.now().truncatedTo(ChronoUnit.MILLIS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        jdbc.update("INSERT INTO upload_history (filename, uploaded_at, total_count, valid_count, invalid_count, file_size) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                safeName, uploadedAt, result.getTotal(), result.getValidCount(), result.getInvalidCount(),
                (long) content.length);

        // 3. 取刚插入的主键（同一事务、同一连接内查询才可靠）
        Long id = jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
        final long historyId = id == null ? 0L : id;

        // 4. 批量写入明细（只有表头的文件 records 为空，跳过批量插入）
        final List<ValidationRecord> records = result.getRecords();
        if (!records.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO validation_record (history_id, row_no, name, email, department, valid, errors) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    new BatchPreparedStatementSetter() {
                        @Override
                        public void setValues(PreparedStatement ps, int i) throws SQLException {
                            ValidationRecord r = records.get(i);
                            ps.setLong(1, historyId);
                            ps.setInt(2, r.getRowNo());
                            ps.setString(3, r.getName());
                            ps.setString(4, r.getEmail());
                            ps.setString(5, r.getDepartment());
                            // SQLite 没有布尔类型，用 0/1 存储
                            ps.setInt(6, r.isValid() ? 1 : 0);
                            ps.setString(7, toJson(r.getErrors()));
                        }

                        @Override
                        public int getBatchSize() {
                            return records.size();
                        }
                    });
        }
        log.info("历史记录已保存：id={}，文件名={}，明细={} 条，上传时间={}", historyId, safeName, records.size(), uploadedAt);

        // 5. 返回与 GET /api/history/{id} 结构一致的详情，前端可直接展示
        return getDetail(historyId);
    }

    /** 历史列表，按上传时间倒序（自增主键随插入单调递增，等价于时间倒序且同一毫秒内顺序稳定） */
    public List<HistorySummary> listHistory() {
        List<HistorySummary> list = jdbc.query(
                "SELECT id, filename, uploaded_at, total_count, valid_count, invalid_count, file_size "
                        + "FROM upload_history ORDER BY id DESC",
                new RowMapper<HistorySummary>() {
                    @Override
                    public HistorySummary mapRow(java.sql.ResultSet rs, int rowNum) throws SQLException {
                        HistorySummary s = new HistorySummary();
                        fillSummary(s, rs);
                        return s;
                    }
                });
        log.debug("查询历史列表：返回 {} 条", list.size());
        return list;
    }

    /**
     * 查询单条历史详情（统计 + 按序号升序排列的明细）。
     *
     * @throws NotFoundException 历史记录不存在
     */
    public HistoryDetail getDetail(long id) {
        // 先查主表
        List<HistoryDetail> list = jdbc.query(
                "SELECT id, filename, uploaded_at, total_count, valid_count, invalid_count, file_size "
                        + "FROM upload_history WHERE id = ?",
                new RowMapper<HistoryDetail>() {
                    @Override
                    public HistoryDetail mapRow(java.sql.ResultSet rs, int rowNum) throws SQLException {
                        HistoryDetail d = new HistoryDetail();
                        fillSummary(d, rs);
                        return d;
                    }
                }, id);
        if (list.isEmpty()) {
            log.warn("查询历史详情失败：记录不存在，id={}", id);
            throw new NotFoundException("未找到该历史记录（id=" + id + "），记录不存在或已被清理");
        }
        HistoryDetail detail = list.get(0);

        // 再查明细；按 row_no 升序保证与上传时记录序号一致
        detail.setRecords(jdbc.query(
                "SELECT row_no, name, email, department, valid, errors FROM validation_record "
                        + "WHERE history_id = ? ORDER BY row_no ASC",
                new RowMapper<ValidationRecord>() {
                    @Override
                    public ValidationRecord mapRow(java.sql.ResultSet rs, int rowNum) throws SQLException {
                        ValidationRecord r = new ValidationRecord();
                        r.setRowNo(rs.getInt("row_no"));
                        r.setName(rs.getString("name"));
                        r.setEmail(rs.getString("email"));
                        r.setDepartment(rs.getString("department"));
                        r.setValid(rs.getInt("valid") == 1);
                        r.setErrors(fromJson(rs.getString("errors")));
                        return r;
                    }
                }, id));
        log.debug("查询历史详情成功：id={}，文件名={}，明细={} 条", id, detail.getFilename(), detail.getRecords().size());
        return detail;
    }

    /**
     * 合格记录 CSV：保留表头 name,email,department，只包含合格记录的三列数据。
     * 结果由历史明细实时生成，因此服务重启后仍可重复下载。
     */
    public String exportValidCsv(long id) {
        HistoryDetail detail = getDetail(id);
        List<String[]> rows = new ArrayList<String[]>();
        // 表头行始终存在（即使没有任何合格记录）
        rows.add(new String[] {RosterValidator.COL_NAME, RosterValidator.COL_EMAIL, RosterValidator.COL_DEPARTMENT});
        for (ValidationRecord r : detail.getRecords()) {
            if (r.isValid()) {
                rows.add(new String[] {r.getName(), r.getEmail(), r.getDepartment()});
            }
        }
        String csv = CsvWriter.write(rows);
        log.info("导出 valid.csv：历史 id={}，数据行 {} 条（另含表头 1 行），{} 字符", id, rows.size() - 1, csv.length());
        return csv;
    }

    /** 不合格记录 CSV：三列数据之外增加记录序号 row_no 和全部错误原因 errors（多个原因以 "; " 分隔） */
    public String exportInvalidCsv(long id) {
        HistoryDetail detail = getDetail(id);
        List<String[]> rows = new ArrayList<String[]>();
        rows.add(new String[] {"row_no", RosterValidator.COL_NAME, RosterValidator.COL_EMAIL,
                RosterValidator.COL_DEPARTMENT, "errors"});
        for (ValidationRecord r : detail.getRecords()) {
            if (!r.isValid()) {
                rows.add(new String[] {String.valueOf(r.getRowNo()), r.getName(), r.getEmail(),
                        r.getDepartment(), joinErrors(r.getErrors())});
            }
        }
        String csv = CsvWriter.write(rows);
        log.info("导出 invalid.csv：历史 id={}，数据行 {} 条（另含表头 1 行），{} 字符", id, rows.size() - 1, csv.length());
        return csv;
    }

    /** 把 ResultSet 当前行映射到 HistorySummary 的公共字段（列表与详情共用） */
    private static void fillSummary(HistorySummary s, java.sql.ResultSet rs) throws SQLException {
        s.setId(rs.getLong("id"));
        s.setFilename(rs.getString("filename"));
        s.setUploadedAt(rs.getString("uploaded_at"));
        s.setTotal(rs.getInt("total_count"));
        s.setValidCount(rs.getInt("valid_count"));
        s.setInvalidCount(rs.getInt("invalid_count"));
        s.setFileSize(rs.getLong("file_size"));
    }

    /** 将一条记录的多个错误原因拼成下载文件里的一列 */
    private static String joinErrors(List<String> errors) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < errors.size(); i++) {
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(errors.get(i));
        }
        return sb.toString();
    }

    /**
     * 清理上传文件名：只保留最后一段名称，去掉控制字符，空白名字兜底为“未命名.csv”，长度上限 200。
     * 仅用于展示与入库，不参与任何文件系统路径拼接。
     */
    private static String sanitizeFilename(String filename) {
        if (filename == null) {
            return "未命名.csv";
        }
        // 同时处理 Windows 与 Unix 路径分隔符
        String name = filename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c >= 32 && c != 127) {
                sb.append(c);
            }
        }
        String cleaned = sb.toString().trim();
        if (cleaned.isEmpty()) {
            return "未命名.csv";
        }
        return cleaned.length() > 200 ? cleaned.substring(0, 200) : cleaned;
    }

    /** 错误列表 → JSON 文本（存入 validation_record.errors 列） */
    private String toJson(List<String> errors) {
        try {
            return objectMapper.writeValueAsString(errors);
        } catch (JsonProcessingException e) {
            log.error("序列化错误信息失败：errors.size={}", errors == null ? 0 : errors.size(), e);
            throw new IllegalStateException("序列化错误信息失败", e);
        }
    }

    /** JSON 文本 → 错误列表（从 validation_record.errors 列读取） */
    private List<String> fromJson(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<String>();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException e) {
            log.error("反序列化错误信息失败：json={}", json, e);
            throw new IllegalStateException("反序列化错误信息失败", e);
        }
    }
}
