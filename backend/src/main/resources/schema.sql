-- 表结构初始化脚本：应用每次启动都会执行，均为幂等语句
CREATE TABLE IF NOT EXISTS upload_history (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    filename      TEXT    NOT NULL,
    uploaded_at   TEXT    NOT NULL,
    total_count   INTEGER NOT NULL,
    valid_count   INTEGER NOT NULL,
    invalid_count INTEGER NOT NULL,
    file_size     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS validation_record (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    history_id  INTEGER NOT NULL,
    row_no      INTEGER NOT NULL,
    name        TEXT    NOT NULL,
    email       TEXT    NOT NULL,
    department  TEXT    NOT NULL,
    valid       INTEGER NOT NULL,
    errors      TEXT    NOT NULL DEFAULT '[]',
    CONSTRAINT fk_record_history FOREIGN KEY (history_id) REFERENCES upload_history (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_record_history ON validation_record (history_id, row_no);
CREATE INDEX IF NOT EXISTS idx_history_uploaded_at ON upload_history (uploaded_at);
