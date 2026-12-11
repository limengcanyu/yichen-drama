package com.yichen.drama.media.playback.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 分区维护用的 DDL 连接：应用账号（yichen_app）只有 DML 权限，
 * 建/删分区必须用迁移账号（yichen_migrator）。所以这里单开一个 1 连接的池子，
 * 只给 {@code PlayLogPartitionJob} 用，不污染业务数据源。
 */
@Configuration
@ConditionalOnProperty(name = "yichen.drama.play-log.partition-job-enabled",
        havingValue = "true", matchIfMissing = true)
public class PlayLogPartitionConfig {

    @Bean(name = "playLogDdlDataSource", destroyMethod = "close")
    public HikariDataSource playLogDdlDataSource(
            @Value("${spring.flyway.url:${spring.datasource.url}}") String url,
            @Value("${spring.flyway.user:${spring.datasource.username}}") String username,
            @Value("${spring.flyway.password:${spring.datasource.password}}") String password) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(username);
        config.setPassword(password);
        config.setPoolName("play-log-ddl");
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(5_000);
        return new HikariDataSource(config);
    }

    @Bean(name = "playLogDdlJdbc")
    public JdbcTemplate playLogDdlJdbc(@Qualifier("playLogDdlDataSource") HikariDataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }
}