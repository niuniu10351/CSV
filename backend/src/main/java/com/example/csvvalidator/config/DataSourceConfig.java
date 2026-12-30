package com.example.csvvalidator.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * SQLite 数据源配置。
 *
 * <p>启动时确保数据文件所在目录存在，并开启外键约束与忙等待超时，
 * 避免本地单文件数据库在多线程访问时直接报 "database is locked"。
 * 表结构初始化由 Spring 执行 classpath 下的 schema.sql 完成（见 application.yml 的 spring.sql.init）。</p>
 */
@Configuration
public class DataSourceConfig {

    private static final Logger log = LoggerFactory.getLogger(DataSourceConfig.class);

    @Bean
    public DataSource dataSource(@Value("${app.db.path:./data/app.db}") String dbPath) throws IOException {
        // 统一转换为绝对路径，避免相对路径受工作目录差异影响
        Path path = Paths.get(dbPath).toAbsolutePath().normalize();
        Path parent = path.getParent();
        if (parent != null) {
            // SQLite 会自动创建数据库文件，但不会创建目录，这里先保证目录存在
            Files.createDirectories(parent);
        }
        log.info("SQLite 数据文件: {}", path);

        // 外键约束：保证验证明细与历史主表的引用完整性；busyTimeout：并发写入时等待锁释放而不是立即报 database is locked
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);

        // 本地单用户场景，直接使用 SQLiteDataSource（每次请求获取新连接），不做连接池
        SQLiteDataSource dataSource = new SQLiteDataSource(config);
        dataSource.setUrl("jdbc:sqlite:" + path.toString());
        log.debug("SQLite 数据源初始化完成：外键约束=ON，busy_timeout=5000ms");
        return dataSource;
    }
}
