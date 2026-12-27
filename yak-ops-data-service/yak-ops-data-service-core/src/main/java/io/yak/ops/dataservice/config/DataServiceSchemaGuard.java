package io.yak.ops.dataservice.config;

import org.apache.commons.lang3.StringUtils;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.sql.DataSource;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * Detects data-service schema drift on startup and adds missing incremental columns.
 *
 * <p>Existing deployments created before later data-service phases may miss columns such as
 * {@code client_ip}. Missing tables still require the baseline SQL because it owns indexes and
 * constraints; missing columns are safe to add in place with plain ALTER statements.</p>
 */
@Slf4j
@Component
public class DataServiceSchemaGuard implements InitializingBean {

    private static final String[] REQUIRED_TABLES = {
            "t_yak_ops_data_service_api",
            "t_yak_ops_data_service_api_key",
            "t_yak_ops_data_service_documentation",
            "t_yak_ops_data_service_call_log",
            "t_yak_ops_data_service_rate_window",
            "t_yak_ops_data_service_call_log_hourly",
            "t_yak_ops_data_service_ip_access_policy",
            "t_yak_ops_data_service_ip_access_rule",
            "t_yak_ops_data_service_consumer",
            "t_yak_ops_data_service_consumer_api_grant",
            "t_yak_ops_data_service_consumer_ip_access_policy",
            "t_yak_ops_data_service_consumer_ip_access_rule",
            "t_yak_ops_data_service_api_version",
            "t_yak_ops_data_service_mask_policy",
            "t_yak_ops_data_service_alert_rule",
            "t_yak_ops_data_service_alert_event"
    };

    private static final List<ColumnMigration> COLUMN_MIGRATIONS = Arrays.asList(
            column("t_yak_ops_data_service_api", "published_version_id", "BIGINT DEFAULT NULL", "BIGINT DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "published_version_no", "INT DEFAULT NULL", "INT DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "draft_dirty", "TINYINT(1) NOT NULL DEFAULT 1",
                    "BOOLEAN NOT NULL DEFAULT TRUE"),
            column("t_yak_ops_data_service_api", "directory", "VARCHAR(128) DEFAULT NULL", "VARCHAR(128) DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "tags", "VARCHAR(500) DEFAULT NULL", "VARCHAR(500) DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "owner", "VARCHAR(64) DEFAULT NULL", "VARCHAR(64) DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "visibility", "VARCHAR(16) NOT NULL DEFAULT 'PROJECT'",
                    "VARCHAR(16) NOT NULL DEFAULT 'PROJECT'"),
            column("t_yak_ops_data_service_api", "filter_config_json", "TEXT NULL", "TEXT"),
            column("t_yak_ops_data_service_api", "source_type", "VARCHAR(64) DEFAULT NULL", "VARCHAR(64) DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "source_ref", "VARCHAR(128) DEFAULT NULL",
                    "VARCHAR(128) DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "source_revision_id", "BIGINT DEFAULT NULL", "BIGINT DEFAULT NULL"),
            column("t_yak_ops_data_service_api", "source_revision_no", "INT DEFAULT NULL", "INT DEFAULT NULL"),
            column("t_yak_ops_data_service_api_key", "consumer_id", "BIGINT DEFAULT NULL", "BIGINT DEFAULT NULL"),
            column("t_yak_ops_data_service_api_version", "filter_config_json", "TEXT NULL", "TEXT"),
            column("t_yak_ops_data_service_api_version", "source_type", "VARCHAR(64) DEFAULT NULL",
                    "VARCHAR(64) DEFAULT NULL"),
            column("t_yak_ops_data_service_api_version", "source_ref", "VARCHAR(128) DEFAULT NULL",
                    "VARCHAR(128) DEFAULT NULL"),
            column("t_yak_ops_data_service_api_version", "source_revision_id", "BIGINT DEFAULT NULL",
                    "BIGINT DEFAULT NULL"),
            column("t_yak_ops_data_service_api_version", "source_revision_no", "INT DEFAULT NULL", "INT DEFAULT NULL"),
            column("t_yak_ops_data_service_call_log", "request_id", "VARCHAR(64) DEFAULT NULL",
                    "VARCHAR(64) DEFAULT NULL"),
            column("t_yak_ops_data_service_call_log", "http_status", "INT DEFAULT NULL", "INT DEFAULT NULL"),
            column("t_yak_ops_data_service_call_log", "error_code", "VARCHAR(32) DEFAULT NULL",
                    "VARCHAR(32) DEFAULT NULL"),
            column("t_yak_ops_data_service_call_log", "consumer_id", "BIGINT DEFAULT NULL", "BIGINT DEFAULT NULL"),
            column("t_yak_ops_data_service_call_log", "client_ip", "VARCHAR(64) DEFAULT NULL",
                    "VARCHAR(64) DEFAULT NULL"));

    private final DataSource dataSource;
    private final boolean autoMigrate;

    public DataServiceSchemaGuard(DataSource dataSource,
                                  @Value("${data-service.schema.auto-migrate:true}") boolean autoMigrate) {
        this.dataSource = dataSource;
        this.autoMigrate = autoMigrate;
    }

    @Override
    public void afterPropertiesSet() {
        try (Connection connection = dataSource.getConnection()) {
            String dialect = dialect(connection);
            if (dialect == null) {
                log.debug("Data Service schema guard skipped for unsupported database: {}",
                        connection.getMetaData().getDatabaseProductName());
                return;
            }
            Set<String> tables = existingTables(connection);
            List<String> missingTables = new ArrayList<>();
            for (String table : REQUIRED_TABLES) {
                if (!tables.contains(lower(table))) {
                    missingTables.add(table);
                }
            }
            if (!missingTables.isEmpty()) {
                log.error("\n====================================================================\n"
                        + "[Data Service] 数据库缺少数据服务表：{}\n"
                        + "请按 docs/data-service/migration.md 或 sql/yak-ops_{}.sql 的 Data Service 段落补齐建表语句。\n"
                        + "缺失表会导致数据服务管理与公网运行接口报错。\n"
                        + "====================================================================",
                        missingTables, dialect);
            }
            List<String> applied = new ArrayList<>();
            List<String> failed = new ArrayList<>();
            for (ColumnMigration migration : COLUMN_MIGRATIONS) {
                if (!tables.contains(lower(migration.table))) {
                    continue;
                }
                if (columnExists(connection, migration.table, migration.column)) {
                    continue;
                }
                if (!autoMigrate) {
                    failed.add(migration.table + "." + migration.column);
                    continue;
                }
                String ddl = alterSql(dialect, migration);
                try (Statement statement = connection.createStatement()) {
                    statement.execute(ddl);
                    applied.add(migration.table + "." + migration.column);
                } catch (SQLException exception) {
                    if (isAlreadyExists(exception)) {
                        applied.add(migration.table + "." + migration.column);
                    } else {
                        failed.add(migration.table + "." + migration.column + "（" + exception.getMessage() + "）");
                    }
                }
            }
            if (!applied.isEmpty()) {
                log.warn("[Data Service] 检测到数据库缺少增量列并已自动补充：{}", applied);
            }
            if (!failed.isEmpty()) {
                log.error("\n====================================================================\n"
                        + "[Data Service] 数据库增量列缺失且未自动补充：{}\n"
                        + "请按 docs/data-service/migration.md 手工执行对应的 ALTER TABLE 语句，否则相关接口会返回 500。\n"
                        + "====================================================================",
                        failed);
            }
        } catch (Exception exception) {
            log.error("[Data Service] 数据库表结构自检失败：{}；如概览或日志接口报错，请按 docs/data-service/migration.md 执行增量迁移",
                    exception.getMessage());
        }
    }

    private Set<String> existingTables(Connection connection) throws SQLException {
        Set<String> tables = new LinkedHashSet<>();
        DatabaseMetaData metadata = connection.getMetaData();
        String catalog = connection.getCatalog();
        String schema = schema(connection);
        try (ResultSet resultSet = metadata.getTables(catalog, schema, "%", null)) {
            while (resultSet.next()) {
                String name = resultSet.getString("TABLE_NAME");
                if (StringUtils.isNotBlank(name)) {
                    tables.add(lower(name));
                }
            }
        }
        return tables;
    }

    private boolean columnExists(Connection connection, String table, String column) throws SQLException {
        DatabaseMetaData metadata = connection.getMetaData();
        String catalog = connection.getCatalog();
        String schema = schema(connection);
        try (ResultSet resultSet = metadata.getColumns(catalog, schema, table, "%")) {
            while (resultSet.next()) {
                String tableName = resultSet.getString("TABLE_NAME");
                String columnName = resultSet.getString("COLUMN_NAME");
                if (table.equalsIgnoreCase(tableName) && column.equalsIgnoreCase(columnName)) {
                    return true;
                }
            }
        }
        return false;
    }

    private String schema(Connection connection) {
        try {
            return connection.getSchema();
        } catch (SQLException | AbstractMethodError exception) {
            return null;
        }
    }

    private String dialect(Connection connection) throws SQLException {
        String product = connection.getMetaData().getDatabaseProductName();
        String normalized = product == null ? "" : product.toLowerCase(Locale.ROOT);
        if (normalized.contains("mysql") || normalized.contains("mariadb")) {
            return "mysql";
        }
        if (normalized.contains("postgresql")) {
            return "postgresql";
        }
        if (normalized.equals("h2")) {
            return "h2";
        }
        return null;
    }

    private String alterSql(String dialect, ColumnMigration migration) {
        String definition = "mysql".equals(dialect) ? migration.mysqlType : migration.standardType;
        if ("mysql".equals(dialect)) {
            return "ALTER TABLE `" + migration.table + "` ADD COLUMN `" + migration.column
                    + "` " + definition;
        }
        return "ALTER TABLE " + migration.table + " ADD COLUMN IF NOT EXISTS "
                + migration.column + " " + definition;
    }

    private boolean isAlreadyExists(SQLException exception) {
        String message = exception.getMessage();
        if (message == null) {
            return false;
        }
        String normalized = message.toLowerCase(Locale.ROOT);
        return normalized.contains("duplicate column") || normalized.contains("already exists");
    }

    private String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static ColumnMigration column(String table, String column, String mysqlType,
                                          String standardType) {
        return new ColumnMigration(table, column, mysqlType, standardType);
    }

    private static final class ColumnMigration {

        private final String table;
        private final String column;
        private final String mysqlType;
        private final String standardType;

        private ColumnMigration(String table, String column, String mysqlType, String standardType) {
            this.table = table;
            this.column = column;
            this.mysqlType = mysqlType;
            this.standardType = standardType;
        }
    }
}
