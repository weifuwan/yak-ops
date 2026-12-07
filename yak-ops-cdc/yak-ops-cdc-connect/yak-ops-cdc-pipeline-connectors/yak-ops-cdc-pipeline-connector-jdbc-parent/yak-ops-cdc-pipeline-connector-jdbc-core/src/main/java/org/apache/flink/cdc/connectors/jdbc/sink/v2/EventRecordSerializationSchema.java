package org.apache.flink.cdc.connectors.jdbc.sink.v2;

import org.apache.flink.cdc.connectors.jdbc.internal.data.JdbcRowData;
import org.apache.flink.cdc.connectors.jdbc.internal.data.RowKind;
import org.apache.flink.cdc.common.converter.JavaObjectConverter;
import org.apache.flink.cdc.common.data.RecordData;
import org.apache.flink.cdc.common.event.CreateTableEvent;
import org.apache.flink.cdc.common.event.DataChangeEvent;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.SchemaChangeEvent;
import org.apache.flink.cdc.common.event.TableId;
import org.apache.flink.cdc.common.schema.Column;
import org.apache.flink.cdc.common.schema.Schema;
import org.apache.flink.cdc.common.utils.Preconditions;
import org.apache.flink.cdc.common.utils.SchemaUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Serializes CDC events into immutable JDBC rows. */
public class EventRecordSerializationSchema implements RecordSerializationSchema<Event> {

    private final Map<TableId, TableInfo> tableInfoMap = new HashMap<>();

    @Override
    public JdbcRowData[] serialize(Event record) throws IOException {
        if (record instanceof SchemaChangeEvent) {
            return new JdbcRowData[] {applySchemaChangeEvent((SchemaChangeEvent) record)};
        }
        if (record instanceof DataChangeEvent) {
            return applyDataChangeEvent((DataChangeEvent) record);
        }
        throw new UnsupportedOperationException("Unsupported event record type: " + record);
    }

    private JdbcRowData applySchemaChangeEvent(SchemaChangeEvent event) {
        TableId tableId = event.tableId();
        Schema newSchema;
        if (event instanceof CreateTableEvent) {
            newSchema = ((CreateTableEvent) event).getSchema();
        } else {
            TableInfo tableInfo = tableInfoMap.get(tableId);
            if (tableInfo == null) {
                throw new IllegalStateException("Schema is not available for table " + tableId);
            }
            newSchema = SchemaUtils.applySchemaChangeEvent(tableInfo.schema, event);
        }
        tableInfoMap.put(tableId, new TableInfo(newSchema));
        return new JdbcRowData(RowKind.SCHEMA_CHANGE, tableId, null, null);
    }

    private JdbcRowData[] applyDataChangeEvent(DataChangeEvent event) {
        TableInfo tableInfo = tableInfoMap.get(event.tableId());
        Preconditions.checkNotNull(tableInfo, event.tableId() + " does not exist");

        List<JdbcRowData> rows = new ArrayList<>(2);
        if (event.before() != null) {
            rows.add(
                    new JdbcRowData(
                            RowKind.DELETE,
                            event.tableId(),
                            tableInfo.schema,
                            serializeRecord(event.tableId(), tableInfo, event.before())));
        }
        if (event.after() != null) {
            rows.add(
                    new JdbcRowData(
                            RowKind.INSERT,
                            event.tableId(),
                            tableInfo.schema,
                            serializeRecord(event.tableId(), tableInfo, event.after())));
        }
        return rows.toArray(new JdbcRowData[0]);
    }

    private Object[] serializeRecord(TableId tableId, TableInfo tableInfo, RecordData record) {
        Preconditions.checkNotNull(record, tableId + " record is null");
        List<Column> columns = tableInfo.schema.getColumns();
        Preconditions.checkArgument(columns.size() == record.getArity());

        Object[] values = new Object[record.getArity()];
        for (int i = 0; i < record.getArity(); i++) {
            Object field = tableInfo.fieldGetters[i].getFieldOrNull(record);
            values[i] = JavaObjectConverter.convertToJava(field, columns.get(i).getType());
        }
        return values;
    }

    private static class TableInfo {
        private final Schema schema;
        private final RecordData.FieldGetter[] fieldGetters;

        private TableInfo(Schema schema) {
            this.schema = schema;
            this.fieldGetters =
                    SchemaUtils.createFieldGetters(schema).toArray(new RecordData.FieldGetter[0]);
        }
    }
}
