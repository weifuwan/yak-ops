package io.yak.ops.modeling.ddl.doris.planning;

import io.yak.ops.modeling.ddl.doris.model.DorisOptions;
import io.yak.ops.modeling.ddl.doris.model.DorisPhysicalTable;
import io.yak.ops.modeling.ddl.doris.model.DorisTableModel;
import io.yak.ops.modeling.ddl.doris.model.ReplicationPlan;
import io.yak.ops.modeling.ddl.doris.schema.DdlGenerator;
import io.yak.ops.modeling.ddl.doris.schema.SchemaInspector;
import io.yak.ops.modeling.ddl.model.DdlColumnDefinition;
import io.yak.ops.modeling.ddl.model.DdlColumnMetadata;
import io.yak.ops.modeling.ddl.model.DdlPlan;
import io.yak.ops.modeling.ddl.model.DdlPublishMode;
import io.yak.ops.modeling.ddl.model.DdlRequest;
import io.yak.ops.plugin.datasource.api.catalog.DataSourceCatalog;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Plans the minimum safe Doris schema change from the live physical table. */
@Component
public class SchemaPlanner {
    private final SchemaInspector inspector;
    private final DdlGenerator generator;
    private final ReplicationPolicy replicationPolicy;

    public SchemaPlanner(SchemaInspector inspector, DdlGenerator generator, ReplicationPolicy replicationPolicy) {
        this.inspector = inspector;
        this.generator = generator;
        this.replicationPolicy = replicationPolicy;
    }

    public DdlPlan plan(Connection connection, DataSourceCatalog catalog, DdlRequest request) {
        DorisOptions options = request.getOptions(DorisOptions.class);
        DorisTableModel tableModel = options.getTableModel();
        List<String> keyFields = generator.resolveKeyFields(request.getTable(), tableModel);
        String database = request.getTable().getDatabase();
        String tableName = request.getTable().getTableName();
        String qualifiedTable = "`" + database.replace("`", "``") + "`.`"
                + tableName.replace("`", "``") + "`";

        DorisPhysicalTable physical = inspector.inspect(connection, catalog, database, tableName);
        if (physical == null) {
            ReplicationPlan replication = replicationPolicy.resolve(connection, options.getReplicationNum());
            List<String> statements = Collections.singletonList(generator.generateCreateTableDdl(
                    request.getTable(), tableModel, replication.getReplicationNum()));
            return new DdlPlan(
                    String.join(";\n\n", statements) + ";", statements, false, keyFields,
                    false, Collections.<String>emptyList(), Collections.<String>emptyList(),
                    false, false, null, replication, DdlPublishMode.INCREMENTAL);
        }

        boolean schemaDrift = hasSchemaDrift(options, physical);
        if (physical.getTableModel() != tableModel
                || !sameIdentifiers(physical.getKeyFields(), keyFields)) {
            return recreate(connection, request, keyFields, qualifiedTable, physical, schemaDrift,
                    Collections.<String>emptyList(), Collections.<String>emptyList());
        }

        Map<String, DdlColumnDefinition> expectedColumns = new LinkedHashMap<>();
        for (DdlColumnDefinition column : request.getTable().getColumns()) {
            expectedColumns.put(column.getName().toLowerCase(Locale.ROOT), column);
        }

        List<String> statements = new ArrayList<>();
        List<String> addedColumns = new ArrayList<>();
        List<String> droppedColumns = new ArrayList<>();
        boolean requiresRecreate = false;

        for (Map.Entry<String, DdlColumnMetadata> entry : physical.getColumns().entrySet()) {
            if (expectedColumns.containsKey(entry.getKey())) {
                continue;
            }
            DdlColumnMetadata actual = entry.getValue();
            droppedColumns.add(actual.getName());
            if (actual.isPrimaryKey() || physical.getProtectedColumns().contains(entry.getKey())) {
                requiresRecreate = true;
            } else {
                statements.add(generator.generateDropColumnDdl(database, tableName, actual.getName()));
            }
        }

        for (Map.Entry<String, DdlColumnDefinition> entry : expectedColumns.entrySet()) {
            DdlColumnMetadata actual = physical.getColumns().get(entry.getKey());
            DdlColumnDefinition expected = entry.getValue();
            if (actual == null) {
                addedColumns.add(expected.getName());
                if (expected.isPrimaryKey() || containsIdentifier(keyFields, expected.getName())
                        || Boolean.FALSE.equals(expected.getNullable())) {
                    requiresRecreate = true;
                } else {
                    statements.add(generator.generateAddColumnDdl(database, tableName, expected));
                }
            } else if (!generator.matches(actual, expected)) {
                requiresRecreate = true;
            }
        }

        if (requiresRecreate) {
            return recreate(connection, request, keyFields, qualifiedTable, physical, schemaDrift,
                    addedColumns, droppedColumns);
        }

        boolean noChanges = statements.isEmpty();
        String ddl = noChanges ? "-- 无需变更" : String.join(";\n\n", statements) + ";";
        return new DdlPlan(
                ddl, statements, noChanges, keyFields,
                true, addedColumns, droppedColumns, !droppedColumns.isEmpty(),
                schemaDrift, physical.getCreateDdl(), null, DdlPublishMode.INCREMENTAL);
    }

    private DdlPlan recreate(
            Connection connection,
            DdlRequest request,
            List<String> keyFields,
            String qualifiedTable,
            DorisPhysicalTable physical,
            boolean schemaDrift,
            List<String> addedColumns,
            List<String> droppedColumns) {
        DorisOptions options = request.getOptions(DorisOptions.class);
        ReplicationPlan replication = replicationPolicy.resolve(connection, options.getReplicationNum());
        List<String> statements = new ArrayList<>();
        statements.add("DROP TABLE IF EXISTS " + qualifiedTable);
        statements.add(generator.generateCreateTableDdl(
                request.getTable(), options.getTableModel(), replication.getReplicationNum()));
        return new DdlPlan(
                String.join(";\n\n", statements) + ";", statements, false, keyFields,
                true, addedColumns, droppedColumns, true, schemaDrift,
                physical.getCreateDdl(), replication, DdlPublishMode.DROP_RECREATE);
    }

    private boolean hasSchemaDrift(DorisOptions options, DorisPhysicalTable physical) {
        if (options.getPreviousTableModel() != null
                && options.getPreviousTableModel() != physical.getTableModel()) {
            return true;
        }
        if (!options.getPreviousKeyFields().isEmpty()
                && !sameIdentifiers(options.getPreviousKeyFields(), physical.getKeyFields())) {
            return true;
        }
        String previous = options.getPreviousPhysicalSchema();
        return previous != null && !previous.trim().isEmpty()
                && !normalize(previous).equals(normalize(physical.getCreateDdl()));
    }

    private String normalize(String value) {
        return value.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private boolean containsIdentifier(List<String> values, String target) {
        return values != null && values.stream().anyMatch(value -> value.equalsIgnoreCase(target));
    }

    private boolean sameIdentifiers(List<String> left, List<String> right) {
        if (left == null || right == null || left.size() != right.size()) {
            return false;
        }
        for (int index = 0; index < left.size(); index++) {
            if (!left.get(index).equalsIgnoreCase(right.get(index))) {
                return false;
            }
        }
        return true;
    }
}