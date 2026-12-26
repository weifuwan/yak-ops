package io.yak.ops.tools.datasource;

import io.yak.ops.common.sql.SqlScriptRunner;
import io.yak.ops.tools.datasource.utils.SchemaUtils;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.sql.DataSource;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.annotation.DbType;

import lombok.extern.slf4j.Slf4j;

/**
 * Executes and validates the Yak Ops 2.0 database baseline.
 *
 * <p>Initialization SQL is destructive and is therefore only executed for an empty database.
 * Existing databases are inspected without running DDL or attempting historical migrations.
 */
@Service
@Slf4j
public class SchemaDao {

    private static final String[] QUARTZ_TABLES = {
            "QRTZ_JOB_DETAILS",
            "QRTZ_TRIGGERS",
            "QRTZ_SIMPLE_TRIGGERS",
            "QRTZ_CRON_TRIGGERS",
            "QRTZ_SIMPROP_TRIGGERS",
            "QRTZ_BLOB_TRIGGERS",
            "QRTZ_CALENDARS",
            "QRTZ_PAUSED_TRIGGER_GRPS",
            "QRTZ_FIRED_TRIGGERS",
            "QRTZ_SCHEDULER_STATE",
            "QRTZ_LOCKS"
    };

    private static final String[] MODELING_TABLES = {
            "t_yak_ops_business_type",
            "t_yak_ops_business_type_related_data_domain",
            "t_yak_ops_dw_layer",
            "t_yak_ops_data_domain",
            "t_yak_ops_business_process",
            "t_yak_ops_data_mart",
            "t_yak_ops_subject_domain",
            "t_yak_ops_dimension_table",
            "t_yak_ops_dimension_table_fields",
            "t_yak_ops_dimension_table_publish",
            "t_yak_ops_model_review",
            "t_yak_ops_model_editor",
            "t_yak_ops_standard_directory",
            "t_yak_ops_field_standard",
            "t_yak_ops_code_standard",
            "t_yak_ops_code_detail",
            "t_yak_ops_unit_standard",
            "t_yak_ops_dictionary_standard",
            "t_yak_ops_indicator_atom",
            "t_yak_ops_indicator_derivative",
            "t_yak_ops_indicator_compose",
            "t_yak_ops_indicator_modifier",
            "t_yak_ops_time_period_category",
            "t_yak_ops_time_period",
            "t_yak_ops_version_management"
    };

    private final DataSource dataSource;

    private final DbType dbType;

    public SchemaDao(DataSource dataSource, DbType dbType) {
        this.dataSource = dataSource;
        this.dbType = dbType;
    }

    /**
     * Returns the current schema's tables and views in deterministic order.
     */
    public List<String> getExistingTables() {
        List<String> tableNames = new ArrayList<>();
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            try (ResultSet tables = metadata.getTables(
                    connection.getCatalog(), connection.getSchema(), "%", null)) {
                while (tables.next()) {
                    String tableType = tables.getString("TABLE_TYPE");
                    String tableName = tables.getString("TABLE_NAME");
                    if (isSchemaObjectType(tableType) && tableName != null) {
                        tableNames.add(tableName);
                    }
                }
            }
            Collections.sort(tableNames, String.CASE_INSENSITIVE_ORDER);
            return tableNames;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to inspect existing database tables", ex);
        }
    }

    public boolean hasExistingTables() {
        return !getExistingTables().isEmpty();
    }

    /**
     * Detect DolphinScheduler tables before interpreting a database as a Yak Ops schema.
     */
    public boolean hasLegacySchemaTables() {
        for (String tableName : getExistingTables()) {
            String normalizedName = tableName.toLowerCase(Locale.ROOT);
            if (normalizedName.startsWith("t_ds_")
                    || normalizedName.startsWith("t_escheduler_")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Executes the complete 2.0 baseline for an empty database.
     *
     * <p>The schema version row is deliberately inserted only after both the core and modeling
     * SQL scripts finish successfully. A version row therefore means the entire baseline ran.
     */
    public void initSchema() {
        String database = dbType.getDb().toLowerCase(Locale.ROOT);
        if (!"mysql".equals(database) && !"postgresql".equals(database) && !"h2".equals(database)) {
            throw new IllegalStateException("Database initialization is not supported for " + database);
        }

        String coreSql = String.format("sql/yak-ops_%s.sql", database);
        String modelingSql = String.format("sql/modeling_%s.sql", database);
        try {
            String schemaVersion = SchemaUtils.getSchemaVersion();
            new SqlScriptRunner(dataSource, coreSql).execute();
            log.info("Executed core database baseline {}", coreSql);

            new SqlScriptRunner(dataSource, modelingSql).execute();
            log.info("Executed modeling database baseline {}", modelingSql);

            insertSchemaVersion(schemaVersion);
            log.info("Initialized database schema at version {}", schemaVersion);
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Failed to initialize Yak Ops database baseline for " + database, ex);
        }
    }

    private void insertSchemaVersion(String version) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO t_yak_ops_version (id, version) VALUES (?, ?)")) {
            statement.setInt(1, 1);
            statement.setString(2, version);
            statement.executeUpdate();
        }
    }

    /**
     * Validates the Quartz tables created by the core SQL baseline. The initializer does not boot Quartz.
     */
    public void validateQuartzSchema() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            for (String tableName : QUARTZ_TABLES) {
                requireTable(metadata, connection, tableName);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to validate Quartz database schema", ex);
        }
    }

    /**
     * Validates the current DataSync and user-preference columns without attempting migration.
     */
    public void validateDataSyncSchema() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            requireColumns(metadata, connection, "t_yak_ops_user_preference",
                    "scene", "item_key", "favorite", "sort_order", "use_count");
            requireColumns(metadata, connection, "t_yak_ops_data_sync_execution_report",
                    "submitted_at", "latest_sequence", "latest_snapshot_json",
                    "final_sequence", "final_snapshot_json", "finalized");
            requireColumns(metadata, connection, "t_yak_ops_data_sync_table_report",
                    "table_key", "latest_metrics_json", "final_metrics_json", "latest_sequence");
            requireColumns(metadata, connection, "t_yak_ops_data_sync_recovery_point",
                    "recovery_point_id", "checkpoint_id", "completed_at",
                    "used_by_workflow_instance_id", "used_by_instance_id");
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to validate DataSync database schema", ex);
        }
    }

    /**
     * Validates the complete 2.0 modeling baseline. This method is read-only.
     */
    public void validateModelingSchema() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            for (String tableName : MODELING_TABLES) {
                requireColumns(metadata, connection, tableName, "project_code");
            }

            requireColumns(metadata, connection, "t_yak_ops_dimension_table", "en_short_name");
            requireColumns(metadata, connection, "t_yak_ops_dimension_table_fields",
                    "ordinal", "field_scale", "datetime_precision", "default_value",
                    "primary_flag", "can_null", "indicator_id", "indicator_type", "indicator_version");
            requireColumns(metadata, connection, "t_yak_ops_dimension_table_publish",
                    "physical_config", "physical_schema", "table_model", "publish_mode",
                    "publish_remark", "key_fields", "ddl_content");
            requireColumns(metadata, connection, "t_yak_ops_model_review",
                    "asset_type", "asset_id", "owner_id", "review_state", "revision", "requester_id",
                    "reviewer_id", "review_note", "target_source", "target_database", "target_model",
                    "target_replicas", "approved_version", "asset_name");
            requireColumns(metadata, connection, "t_yak_ops_model_editor", "review_id", "user_id", "membership_id");
            requireColumns(metadata, connection, "t_yak_ops_indicator_modifier", "dw_type");
            requireColumns(metadata, connection, "t_yak_ops_indicator_atom", "dw_type");
            requireColumns(metadata, connection, "t_yak_ops_indicator_derivative", "dw_type");
            requireColumns(metadata, connection, "t_yak_ops_indicator_compose", "dw_type");
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to validate modeling database schema", ex);
        }
    }

    private void requireColumns(
            DatabaseMetaData metadata,
            Connection connection,
            String tableName,
            String... columnNames) throws SQLException {
        requireTable(metadata, connection, tableName);
        for (String columnName : columnNames) {
            if (!columnExists(metadata, connection, tableName, columnName)) {
                throw new IllegalStateException(
                        "Database schema is missing required column " + tableName + "." + columnName);
            }
        }
    }

    private void requireTable(DatabaseMetaData metadata, Connection connection, String tableName)
            throws SQLException {
        if (!tableExists(metadata, connection, tableName)) {
            throw new IllegalStateException("Required database table is missing: " + tableName);
        }
    }

    private boolean tableExists(DatabaseMetaData metadata, Connection connection, String tableName)
            throws SQLException {
        String[] candidates = {
                tableName,
                tableName.toLowerCase(Locale.ROOT),
                tableName.toUpperCase(Locale.ROOT)
        };
        for (String candidate : candidates) {
            try (ResultSet tables = metadata.getTables(
                    connection.getCatalog(), connection.getSchema(), candidate, null)) {
                while (tables.next()) {
                    String actualName = tables.getString("TABLE_NAME");
                    if (tableName.equalsIgnoreCase(actualName)
                            && isTableType(tables.getString("TABLE_TYPE"))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isSchemaObjectType(String tableType) {
        return isTableType(tableType) || "VIEW".equalsIgnoreCase(tableType);
    }

    private boolean isTableType(String tableType) {
        return "TABLE".equalsIgnoreCase(tableType) || "BASE TABLE".equalsIgnoreCase(tableType);
    }

    private boolean columnExists(
            DatabaseMetaData metadata,
            Connection connection,
            String tableName,
            String columnName) throws SQLException {
        String[] tableCandidates = {
                tableName,
                tableName.toLowerCase(Locale.ROOT),
                tableName.toUpperCase(Locale.ROOT)
        };
        String[] columnCandidates = {
                columnName,
                columnName.toLowerCase(Locale.ROOT),
                columnName.toUpperCase(Locale.ROOT)
        };
        for (String tableCandidate : tableCandidates) {
            for (String columnCandidate : columnCandidates) {
                try (ResultSet columns = metadata.getColumns(
                        connection.getCatalog(), connection.getSchema(), tableCandidate, columnCandidate)) {
                    while (columns.next()) {
                        String actualTableName = columns.getString("TABLE_NAME");
                        String actualColumnName = columns.getString("COLUMN_NAME");
                        if (tableName.equalsIgnoreCase(actualTableName)
                                && columnName.equalsIgnoreCase(actualColumnName)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public String getCurrentVersion() {
        try (
                Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT version FROM t_yak_ops_version");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                return null;
            }
            String version = resultSet.getString(1);
            if (resultSet.next()) {
                throw new IllegalStateException(
                        "t_yak_ops_version must contain exactly one schema version row");
            }
            return version;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to read t_yak_ops_version", ex);
        }
    }
}
