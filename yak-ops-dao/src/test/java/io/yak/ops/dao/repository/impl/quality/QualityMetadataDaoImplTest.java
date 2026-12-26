package io.yak.ops.dao.repository.impl.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.yak.ops.dao.BaseDaoTest;
import io.yak.ops.dao.entity.DataSource;
import io.yak.ops.dao.entity.DimensionTableFieldPO;
import io.yak.ops.dao.model.PublishedQualityTableRow;
import io.yak.ops.dao.repository.quality.QualityMetadataDao;
import io.yak.ops.spi.enums.DbType;

import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

class QualityMetadataDaoImplTest extends BaseDaoTest {

    @Autowired
    private QualityMetadataDao qualityMetadataDao;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void prepareTables() {
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS t_yak_ops_dimension_table ("
                + "id varchar(32) NOT NULL PRIMARY KEY, project_code bigint NOT NULL, "
                + "table_name varchar(500), cn_name varchar(500), remark varchar(2048), create_by varchar(100), director varchar(32), "
                + "submit boolean, create_time timestamp, update_time timestamp)");
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS t_yak_ops_dimension_table_fields ("
                + "id varchar(32) NOT NULL PRIMARY KEY, project_code bigint NOT NULL, table_id varchar(32), "
                + "ordinal integer, field_name varchar(50), cn_name varchar(255), data_type varchar(50), "
                + "length integer, field_precision integer, field_scale integer, datetime_precision integer, "
                + "default_value varchar(255), remark varchar(2048), primary_flag boolean, can_null boolean, "
                + "source_tb varchar(100), source_field varchar(100), field_type varchar(50), unit_id varchar(32), "
                + "field_std_id varchar(32), code_std_id varchar(32), indicator_id varchar(32), "
                + "indicator_type varchar(32), indicator_version integer, create_by varchar(100), "
                + "create_time timestamp, update_by varchar(100), update_time timestamp)");
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS t_yak_ops_dimension_table_publish ("
                + "id varchar(32) NOT NULL PRIMARY KEY, project_code bigint NOT NULL, table_id varchar(32) NOT NULL, "
                + "version_id varchar(32), version_number integer, datasource_id integer NOT NULL, "
                + "datasource_name varchar(255), table_model varchar(32), publish_mode varchar(32), "
                + "publish_remark text, key_fields text, target_database varchar(255) NOT NULL, "
                + "target_table varchar(255) NOT NULL, ddl_content text, ddl_hash varchar(64), "
                + "physical_config text, physical_schema text, status varchar(32) NOT NULL, "
                + "error_message text, execution_duration_ms bigint, started_at timestamp, finished_at timestamp, "
                + "create_by varchar(100), create_time timestamp, update_by varchar(100), update_time timestamp)");
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_monitor_rule WHERE project_code IN (1001, 1002)");
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_monitor WHERE project_code IN (1001, 1002)");
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_rule WHERE project_code IN (1001, 1002)");
        jdbcTemplate.update("DELETE FROM t_yak_ops_dimension_table_fields WHERE project_code IN (1001, 1002)");
        jdbcTemplate.update("DELETE FROM t_yak_ops_dimension_table_publish WHERE project_code IN (1001, 1002)");
        jdbcTemplate.update("DELETE FROM t_yak_ops_dimension_table WHERE project_code IN (1001, 1002)");
        insertSource(100, 1001L, DbType.DORIS);
        insertSource(200, 1002L, DbType.DORIS);
        insertMetadata();
    }

    @Test
    void queriesLatestSuccessfulPublishedTableWithCoverageCounts() {
        IPage<PublishedQualityTableRow> page = qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, null,
                null, null, null, null);

        assertEquals(1, page.getTotal());
        PublishedQualityTableRow row = page.getRecords().get(0);
        assertEquals("table-1", row.getDimensionTableId());
        assertEquals("dim_order", row.getDimensionTableName());
        assertEquals("订单维度", row.getTableCnName());
        assertEquals("owner-1001", row.getTableOwner());
        assertEquals("publish-latest", row.getPublishId());
        assertEquals(Integer.valueOf(100), row.getDatasourceId());
        assertEquals("warehouse", row.getDatabaseName());
        assertEquals("dim_order_physical", row.getTargetTable());
        assertEquals(Integer.valueOf(2), row.getFieldCount());
        assertEquals(Integer.valueOf(1), row.getRuleCount());
        assertEquals(Integer.valueOf(1), row.getEnabledRuleCount());
        assertEquals(Integer.valueOf(1), row.getLinkedRuleCount());
        assertEquals(Integer.valueOf(1), row.getMonitorCount());
    }

    @Test
    void filtersByKeywordDatasourceAndActiveProject() {
        assertEquals(1, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, "%订单%", 100,
                null, null, null, null).getTotal());
        assertEquals(0, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, 999,
                null, null, null, null).getTotal());
        assertEquals(0, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, "%missing%", null,
                null, null, null, null).getTotal());
        assertEquals(1, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, null,
                "owner-1001", null, null, null).getTotal());
        assertEquals(0, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, null,
                "other-owner", null, null, null).getTotal());
        assertEquals(0, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, null,
                null, true, null, null).getTotal());
        assertEquals(0, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, null,
                null, null, true, null).getTotal());
        assertEquals(0, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, null,
                null, null, null, true).getTotal());

        PublishedQualityTableRow detail = qualityMetadataDao.queryPublishedTable(1001L, "table-1");
        assertNotNull(detail);
        assertEquals("publish-latest", detail.getPublishId());
        assertNull(qualityMetadataDao.queryPublishedTable(1002L, "table-1"));

        List<PublishedQualityTableRow> batch = qualityMetadataDao.queryPublishedTablesByIds(
                1001L, Arrays.asList("table-1", "table-2"));
        assertEquals(1, batch.size());
        assertEquals("table-1", batch.get(0).getDimensionTableId());

        List<DimensionTableFieldPO> fields = qualityMetadataDao.queryFields(1001L, "table-1");
        assertEquals(2, fields.size());
        assertEquals("order_id", fields.get(0).getFieldName());
        assertEquals(1001L, fields.get(1).getProjectCode().longValue());
    }

    @Test
    void filtersTablesWhoseEnabledRulesHaveNoMonitor() {
        jdbcTemplate.update("DELETE FROM t_yak_ops_quality_monitor_rule WHERE project_code = 1001");
        assertEquals(1, qualityMetadataDao.queryPublishedTables(
                new Page<PublishedQualityTableRow>(1, 20), 1001L, null, null,
                null, null, null, true).getTotal());
    }

    @Test
    void sourceOptionsFollowLatestSuccessfulPublishAndExcludeUnrelatedConnections() {
        insertSource(101, 1001L, DbType.DORIS);
        insertSource(102, 1001L, DbType.MYSQL);
        insertSource(103, 1001L, DbType.DORIS);
        Timestamp now = Timestamp.valueOf("2026-01-05 10:00:00");
        insertTable("second", 1001L, "second", "同一数据源", true);
        insertPublish("second-old", 1001L, "second", 1, 101, "wh", "old", "SUCCESS",
                Timestamp.valueOf("2026-01-04 10:00:00"));
        insertPublish("second-current", 1001L, "second", 2, 100, "wh", "current", "SUCCESS", now);
        insertPublish("second-failed", 1001L, "second", 3, 101, "wh", "failed", "FAILED",
                Timestamp.valueOf("2026-01-06 10:00:00"));
        insertTable("wrong-type", 1001L, "wrong_type", "其他类型", true);
        insertPublish("wrong-type-pub", 1001L, "wrong-type", 1, 102, "wh", "other", "SUCCESS", now);
        insertTable("foreign", 1001L, "foreign_source", "其他工作空间", true);
        insertPublish("foreign-pub", 1001L, "foreign", 1, 200, "wh", "foreign", "SUCCESS", now);

        List<DataSource> sources = qualityMetadataDao.queryPublishedDataSources(1001L);
        assertEquals(1, sources.size());
        assertEquals(Integer.valueOf(100), sources.get(0).getId());
        assertEquals("source-100", sources.get(0).getName());
        assertNull(sources.get(0).getConnectionParams());
        assertNull(qualityMetadataDao.queryPublishedTable(1001L, "wrong-type"));
        assertNull(qualityMetadataDao.queryPublishedTable(1001L, "foreign"));
        assertEquals(0, qualityMetadataDao.queryPublishedDataSources(9999L).size());
    }

    private void insertSource(int id, long projectCode, DbType type) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_datasource "
                + "(id, project_code, name, type, user_id, connection_params, create_time) "
                + "VALUES (?, ?, ?, ?, 1, '{}', CURRENT_TIMESTAMP)",
                id, projectCode, "source-" + id, type.getCode());
    }

    private void insertMetadata() {
        Timestamp latestTime = Timestamp.valueOf("2026-01-02 10:00:00");
        insertTable("table-1", 1001L, "dim_order", "订单维度", true);
        insertTable("table-2", 1001L, "dim_hidden", "未提交", false);
        insertTable("table-other", 1002L, "dim_order", "其他项目", true);

        insertPublish("publish-old", 1001L, "table-1", 1, 100, "warehouse",
                "dim_order_old", "SUCCESS", Timestamp.valueOf("2026-01-01 10:00:00"));
        insertPublish("publish-latest", 1001L, "table-1", 2, 100, "warehouse",
                "dim_order_physical", "SUCCESS", latestTime);
        insertPublish("publish-failed", 1001L, "table-1", 3, 100, "warehouse",
                "dim_order_failed", "FAILED", Timestamp.valueOf("2026-01-03 10:00:00"));
        insertPublish("publish-hidden", 1001L, "table-2", 1, 100, "warehouse",
                "dim_hidden", "SUCCESS", latestTime);
        insertPublish("publish-other", 1002L, "table-other", 1, 200, "other_db",
                "dim_order_other", "SUCCESS", Timestamp.valueOf("2026-01-04 10:00:00"));

        insertField("field-1", 1001L, "table-1", 1, "order_id", "订单ID");
        insertField("field-2", 1001L, "table-1", 2, "order_amount", "订单金额");

        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_rule "
                + "(project_code, dimension_table_id, rule_name, template_code, template_name, rule_scope, "
                + "quality_dimension, severity, thresholds_json, threshold_summary, enabled) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                1001L, "table-1", "行数规则", "TABLE_ROW_COUNT_FIXED", "表行数-固定值", "TABLE",
                "TIMELINESS", "WEAK", "[]", "表行数-固定值 >0", true);
        Long ruleId = jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_rule WHERE project_code = 1001 AND rule_name = '行数规则'",
                Long.class);
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_monitor "
                + "(project_code, monitor_name, dimension_table_id, owner_name, "
                + "block_policy_json, alert_policy_json, task_code, workflow_definition_code) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                1001L, "监控", "table-1", "owner-1", "[]", "[]", 20001L, 30001L);
        Long monitorId = jdbcTemplate.queryForObject(
                "SELECT id FROM t_yak_ops_quality_monitor WHERE project_code = 1001 AND monitor_name = '监控'",
                Long.class);
        jdbcTemplate.update("INSERT INTO t_yak_ops_quality_monitor_rule (project_code, monitor_id, rule_id) "
                + "VALUES (?, ?, ?)", 1001L, monitorId, ruleId);
    }

    private void insertTable(String id, long projectCode, String tableName, String cnName, boolean submit) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_dimension_table "
                + "(id, project_code, table_name, cn_name, remark, create_by, submit, create_time, update_time) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, projectCode, tableName, cnName, "remark", "owner-" + projectCode, submit,
                new Timestamp(System.currentTimeMillis()), new Timestamp(System.currentTimeMillis()));
    }

    private void insertPublish(String id, long projectCode, String tableId, int version, int datasourceId,
                               String database, String targetTable, String status, Timestamp createTime) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_dimension_table_publish "
                + "(id, project_code, table_id, version_number, datasource_id, datasource_name, "
                + "target_database, target_table, status, create_time) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, projectCode, tableId, version, datasourceId, "Doris", database,
                targetTable, status, createTime);
    }

    private void insertField(String id, long projectCode, String tableId, int ordinal,
                             String fieldName, String cnName) {
        jdbcTemplate.update("INSERT INTO t_yak_ops_dimension_table_fields "
                + "(id, project_code, table_id, ordinal, field_name, cn_name, data_type, "
                + "primary_flag, can_null) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, projectCode, tableId, ordinal, fieldName, cnName, "VARCHAR", ordinal == 1, false);
    }
}
