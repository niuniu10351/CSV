package com.example.csvvalidator.service;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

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
 * 校验 + 历史记录持久化。
 */
@Service
public class HistoryService {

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
     * 校验并保存一次成功的上传。校验失败时抛出 {@link com.example.csvvalidator.validation.ValidationException}，
     * 不会写入任何历史记录。
     */
    @Transactional
    public HistoryDetail validateAndSave(String filename, byte[] content) {
        final ValidationResult result = validator.validate(content);
        final String safeName = sanitizeFilename(filename);
        final String uploadedAt = OffsetDateTime.now().truncatedTo(ChronoUnit.MILLIS)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);

        jdbc.update("INSERT INTO upload_history (filename, uploaded_at, total_count, valid_count, invalid_count, file_size) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                safeName, uploadedAt, result.getTotal(), result.getValidCount(), result.getInvalidCount(),
                (long) content.length);
        Long id = jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
        final long historyId = id == null ? 0L : id;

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
                            ps.setInt(6, r.isValid() ? 1 : 0);
                            ps.setString(7, toJson(r.getErrors()));
                        }

                        @Override
                        public int getBatchSize() {
                            return records.size();
                        }
                    });
        }
        return getDetail(historyId);
    }

    /** 历史列表，按上传时间倒序（自增主键随插入单调递增，等价于时间倒序且同一毫秒内顺序稳定） */
    public List<HistorySummary> listHistory() {
        return jdbc.query(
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
    }

    public HistoryDetail getDetail(long id) {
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
            throw new NotFoundException("未找到该历史记录（id=" + id + "），可能已被删除");
        }
        HistoryDetail detail = list.get(0);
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
        return detail;
    }

    /** 合格记录 CSV：保留表头 name,email,department，只包含合格记录的三列数据 */
    public String exportValidCsv(long id) {
        HistoryDetail detail = getDetail(id);
        List<String[]> rows = new ArrayList<String[]>();
        rows.add(new String[] {RosterValidator.COL_NAME, RosterValidator.COL_EMAIL, RosterValidator.COL_DEPARTMENT});
        for (ValidationRecord r : detail.getRecords()) {
            if (r.isValid()) {
                rows.add(new String[] {r.getName(), r.getEmail(), r.getDepartment()});
            }
        }
        return CsvWriter.write(rows);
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
        return CsvWriter.write(rows);
    }

    public String getFilename(long id) {
        List<String> names = jdbc.query("SELECT filename FROM upload_history WHERE id = ?",
                new RowMapper<String>() {
                    @Override
                    public String mapRow(java.sql.ResultSet rs, int rowNum) throws SQLException {
                        return rs.getString(1);
                    }
                }, id);
        if (names.isEmpty()) {
            throw new NotFoundException("未找到该历史记录（id=" + id + "），可能已被删除");
        }
        return names.get(0);
    }

    private static void fillSummary(HistorySummary s, java.sql.ResultSet rs) throws SQLException {
        s.setId(rs.getLong("id"));
        s.setFilename(rs.getString("filename"));
        s.setUploadedAt(rs.getString("uploaded_at"));
        s.setTotal(rs.getInt("total_count"));
        s.setValidCount(rs.getInt("valid_count"));
        s.setInvalidCount(rs.getInt("invalid_count"));
        s.setFileSize(rs.getLong("file_size"));
    }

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

    private static String sanitizeFilename(String filename) {
        if (filename == null) {
            return "未命名.csv";
        }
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

    private String toJson(List<String> errors) {
        try {
            return objectMapper.writeValueAsString(errors);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化错误信息失败", e);
        }
    }

    private List<String> fromJson(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<String>();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("反序列化错误信息失败", e);
        }
    }
}
