package org.apache.flink.cdc.connectors.jdbc.mysql.dialect;

import org.apache.flink.cdc.common.event.AddColumnEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Column;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.types.DataType;
import org.apache.flink.cdc.common.types.DataTypes;
import org.apache.flink.cdc.connectors.jdbc.mysql.type.MySqlTypeTransformer;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for MySQL DDL column types and nullability. */
class MySqlDialectTest {

    private static final MySqlDialect DIALECT = new MySqlDialect();
    private static final TableId TABLE_ID =
            TableId.tableId("yak_e2e_target", "orders_flink_cdc");

    @Test
    void dialectCanBeSerializedForFlinkOperators() throws Exception {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                ObjectOutputStream output = new ObjectOutputStream(bytes)) {
            output.writeObject(DIALECT);
            output.flush();
            assertTrue(bytes.size() > 0);
        }
    }

    @Test
    void createTablePreservesOrdersSchema() {
        Schema schema =
                Schema.newBuilder()
                        .physicalColumn("id", DataTypes.BIGINT().notNull())
                        .physicalColumn("order_no", DataTypes.VARCHAR(64).notNull())
                        .physicalColumn("customer_name", DataTypes.VARCHAR(180).notNull())
                        .physicalColumn("amount", DataTypes.DECIMAL(14, 2).notNull())
                        .physicalColumn("quantity", DataTypes.INT().notNull())
                        .physicalColumn("order_status", DataTypes.VARCHAR(24).notNull())
                        .physicalColumn("order_date", DataTypes.DATE())
                        .physicalColumn("created_at", DataTypes.TIMESTAMP(3).notNull())
                        .physicalColumn("updated_at", DataTypes.TIMESTAMP(3))
                        .physicalColumn("tracking_code", DataTypes.VARCHAR(60))
                        .physicalColumn("risk_score", DataTypes.DECIMAL(10, 2))
                        .primaryKey("id")
                        .build();

        String ddl = DIALECT.buildCreateTableSql(TABLE_ID, schema, true);

        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS"), ddl);
        assertTrue(ddl.contains("`id` BIGINT NOT NULL"), ddl);
        assertTrue(ddl.contains("`order_no` VARCHAR(64) NOT NULL"), ddl);
        assertTrue(ddl.contains("`customer_name` VARCHAR(180) NOT NULL"), ddl);
        assertTrue(ddl.contains("`amount` DECIMAL(14,2) NOT NULL"), ddl);
        assertTrue(ddl.contains("`quantity` INT NOT NULL"), ddl);
        assertTrue(ddl.contains("`order_status` VARCHAR(24) NOT NULL"), ddl);
        assertTrue(ddl.contains("`order_date` DATE"), ddl);
        assertTrue(ddl.contains("`created_at` DATETIME(3) NOT NULL"), ddl);
        assertTrue(ddl.contains("`updated_at` DATETIME(3)"), ddl);
        assertTrue(ddl.contains("`tracking_code` VARCHAR(60)"), ddl);
        assertTrue(ddl.contains("`risk_score` DECIMAL(10,2)"), ddl);
        assertTrue(ddl.contains("PRIMARY KEY (`id`)"), ddl);
        assertFalse(ddl.contains("NOT NULL NOT NULL"), ddl);
        assertFalse(ddl.contains("`created_at` TIMESTAMP"), ddl);
        assertFalse(ddl.contains("`updated_at` TIMESTAMP"), ddl);
        assertFalse(ddl.contains("`order_date` DATE NOT NULL"), ddl);
        assertFalse(ddl.contains("`updated_at` DATETIME(3) NOT NULL"), ddl);
        assertFalse(ddl.contains("`tracking_code` VARCHAR(60) NOT NULL"), ddl);
        assertFalse(ddl.contains("`risk_score` DECIMAL(10,2) NOT NULL"), ddl);
    }

    @Test
    void mapsTimestampAndLocalZonedTimestampToDifferentMysqlTypes() {
        assertEquals(
                "`created_at` DATETIME(3) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn(
                                "created_at", DataTypes.TIMESTAMP(3).notNull())));
        assertEquals(
                "`updated_at` DATETIME(3)",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("updated_at", DataTypes.TIMESTAMP(3))));
        assertEquals(
                "`created_at` DATETIME NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn(
                                "created_at", DataTypes.TIMESTAMP(0).notNull())));
        assertEquals(
                "`server_time` TIMESTAMP(3) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn(
                                "server_time", DataTypes.TIMESTAMP_LTZ(3).notNull())));
        assertEquals(
                "`server_time` TIMESTAMP",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("server_time", DataTypes.TIMESTAMP_LTZ(0))));
    }

    @Test
    void keepsNullabilityForVarcharCharDecimalAndNumericColumns() {
        assertEquals(
                "`order_no` VARCHAR(64) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("order_no", DataTypes.VARCHAR(64).notNull())));
        assertEquals(
                "`order_no` VARCHAR(64)",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("order_no", DataTypes.VARCHAR(64))));
        assertEquals(
                "`code` CHAR(8) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("code", DataTypes.CHAR(8).notNull())));
        assertEquals(
                "`amount` DECIMAL(14,2) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("amount", DataTypes.DECIMAL(14, 2).notNull())));
        assertEquals(
                "`quantity` INT NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("quantity", DataTypes.INT().notNull())));
        assertEquals(
                "`weight` FLOAT NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("weight", DataTypes.FLOAT().notNull())));
        assertEquals(
                "`rate` DOUBLE NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("rate", DataTypes.DOUBLE().notNull())));
    }

    @Test
    void retainsDateTimeAndBinaryNullability() {
        assertEquals(
                "`order_date` DATE NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("order_date", DataTypes.DATE().notNull())));
        assertEquals(
                "`delivery_time` TIME(3) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("delivery_time", DataTypes.TIME(3).notNull())));
        assertEquals(
                "`delivery_time` TIME",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("delivery_time", DataTypes.TIME(0))));
        assertEquals(
                "`binary_key` BINARY(8) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn(
                                "binary_key", DataTypes.BINARY(8).notNull())));
        assertEquals(
                "`binary_key` VARBINARY(8) NOT NULL",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn(
                                "binary_key", DataTypes.VARBINARY(8).notNull())));
    }

    @Test
    void addColumnUsesSameDatetimeAndNullabilityRules() {
        Column createdAt =
                Column.physicalColumn("created_at", DataTypes.TIMESTAMP(3).notNull());
        Column trackingCode =
                Column.physicalColumn("tracking_code", DataTypes.VARCHAR(60));

        String ddl =
                DIALECT.buildAlterAddColumnsSql(
                        TABLE_ID,
                        List.of(
                                AddColumnEvent.after(createdAt, "id"),
                                AddColumnEvent.last(trackingCode)));

        assertTrue(ddl.contains("ADD COLUMN `created_at` DATETIME(3) NOT NULL AFTER `id`"), ddl);
        assertTrue(ddl.contains("ADD COLUMN `tracking_code` VARCHAR(60)"), ddl);
        assertFalse(ddl.contains("`tracking_code` VARCHAR(60) NOT NULL"), ddl);
        assertFalse(ddl.contains("NOT NULL NOT NULL"), ddl);
    }

    @Test
    void modifyColumnUsesSameDatetimeAndNullabilityRules() {
        String requiredDateTime =
                DIALECT.buildAlterColumnTypeSql(
                        TABLE_ID, "created_at", DataTypes.TIMESTAMP(3).notNull());
        String nullableDateTime =
                DIALECT.buildAlterColumnTypeSql(
                        TABLE_ID, "updated_at", DataTypes.TIMESTAMP(3));
        String requiredVarchar =
                DIALECT.buildAlterColumnTypeSql(
                        TABLE_ID, "order_no", DataTypes.VARCHAR(64).notNull());

        assertTrue(requiredDateTime.contains("MODIFY COLUMN `created_at` DATETIME(3) NOT NULL"),
                requiredDateTime);
        assertTrue(nullableDateTime.contains("MODIFY COLUMN `updated_at` DATETIME(3)"),
                nullableDateTime);
        assertFalse(nullableDateTime.contains("NOT NULL"), nullableDateTime);
        assertTrue(requiredVarchar.contains("MODIFY COLUMN `order_no` VARCHAR(64) NOT NULL"),
                requiredVarchar);
    }

    @Test
    void transformerSeparatesMysqlTypeNameFromNullability() {
        assertType(DataTypes.VARCHAR(64).notNull(), "VARCHAR(64)", false);
        assertType(DataTypes.VARCHAR(64), "VARCHAR(64)", true);
        assertType(DataTypes.DECIMAL(14, 2).notNull(), "DECIMAL(14,2)", false);
        assertType(DataTypes.INT().notNull(), "INT", false);
        assertType(DataTypes.CHAR(8).notNull(), "CHAR(8)", false);
        assertType(DataTypes.FLOAT().notNull(), "FLOAT", false);
        assertType(DataTypes.DOUBLE().notNull(), "DOUBLE", false);
        assertType(DataTypes.BINARY(8).notNull(), "BINARY(8)", false);
        assertType(DataTypes.DATE().notNull(), "DATE", false);
        assertType(DataTypes.TIME(3).notNull(), "TIME(3)", false);
        assertType(DataTypes.TIMESTAMP(3).notNull(), "DATETIME(3)", false);
        assertType(DataTypes.TIMESTAMP_LTZ(3).notNull(), "TIMESTAMP(3)", false);
        assertType(DataTypes.TIMESTAMP_TZ(3).notNull(), "TIMESTAMP(3)", false);
    }

    @Test
    void createTableConvertsTypedDefaultExpressions() {
        assertEquals(
                "`name` VARCHAR(80) DEFAULT 'O''Reilly'",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("name", DataTypes.VARCHAR(80), null, "'O''Reilly'")));
        assertEquals(
                "`amount` DECIMAL(8,2) DEFAULT -12.50",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn("amount", DataTypes.DECIMAL(8, 2), null, "-12.50")));
        assertEquals(
                "`created_at` DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3)",
                DIALECT.buildColumnStmt(
                        Column.physicalColumn(
                                "created_at", DataTypes.TIMESTAMP(3), null, "CURRENT_TIMESTAMP(3)")));
    }

    @Test
    void alterAddColumnUsesSameDefaultValueConversion() {
        String ddl =
                DIALECT.buildAlterAddColumnsSql(
                        TABLE_ID,
                        List.of(
                                AddColumnEvent.last(
                                        Column.physicalColumn(
                                                "name", DataTypes.VARCHAR(80), null, "'Yak'"))));
        assertTrue(ddl.contains("ADD COLUMN `name` VARCHAR(80) DEFAULT 'Yak'"), ddl);
    }

    @Test
    void unsupportedDefaultFailsByDefault() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new MySqlDialect("FAIL")
                                .buildColumnStmt(
                                        Column.physicalColumn(
                                                "id", DataTypes.VARCHAR(36), null, "uuid_generate_v4()")));
    }

    @Test
    void omitPolicyDoesNotHideInvalidTextDefaultSyntax() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new MySqlDialect("OMIT_WITH_WARNING")
                                .buildColumnStmt(
                                        Column.physicalColumn(
                                                "description",
                                                DataTypes.STRING(),
                                                null,
                                                "'unterminated")));
    }

    @Test
    void unsupportedTextDefaultIsNotSilentlyDiscarded() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        DIALECT.buildColumnStmt(
                                Column.physicalColumn(
                                        "description", DataTypes.STRING(), null, "'description'")));
    }

    @Test
    void unsupportedDefaultCanBeOmittedWithWarning() {
        String ddl =
                new MySqlDialect("OMIT_WITH_WARNING")
                        .buildColumnStmt(
                                Column.physicalColumn(
                                        "id", DataTypes.VARCHAR(36), null, "uuid_generate_v4()"));
        assertFalse(ddl.contains("DEFAULT"), ddl);
    }

    private static void assertType(DataType logicalType, String expectedType, boolean nullable) {
        assertEquals(expectedType, logicalType.accept(new MySqlTypeTransformer()));
        assertEquals(nullable, logicalType.isNullable());
    }
}
