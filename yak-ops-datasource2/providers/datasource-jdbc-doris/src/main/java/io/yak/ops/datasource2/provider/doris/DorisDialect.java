package io.yak.ops.datasource2.provider.doris;

import io.yak.ops.datasource2.provider.jdbc.operation.JdbcDialect;
import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.rel.ColumnDefinition;
import io.yak.ops.meta.api.rel.Partition;
import io.yak.ops.meta.api.rel.TableDefinition;
import io.yak.ops.meta.api.rel.TableLayout;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DorisDialect extends JdbcDialect {

    private static final Pattern MODEL = Pattern.compile(
            "(?im)^\\s*(UNIQUE|DUPLICATE|AGGREGATE|PRIMARY)\\s+KEY\\s*\\(((?:`(?:``|[^`])*`|[^)`])*)\\)");
    private static final Pattern IDENTIFIER = Pattern.compile("`((?:``|[^`])*)`");

    public DorisDialect() {
        super(Capability.BUCKETS);
    }

    @Override
    public TableLayout layout(Connection connection, NameIdentifier table, String engine) throws SQLException {
        if (!"OLAP".equalsIgnoreCase(engine)) {
            return TableLayout.EMPTY;
        }
        List<String> keys = new ArrayList<>();
        List<Partition> partitions = new ArrayList<>();
        String model = null;
        try (Statement statement = connection.createStatement()) {
            try (ResultSet rows = statement.executeQuery("SHOW CREATE TABLE " + tableName(table))) {
                if (rows.next()) {
                    Matcher match = MODEL.matcher(rows.getString(2));
                    if (match.find()) {
                        model = match.group(1).toUpperCase(Locale.ROOT);
                        Matcher identifier = IDENTIFIER.matcher(match.group(2));
                        while (identifier.find()) {
                            keys.add(identifier.group(1).replace("``", "`"));
                        }
                    }
                }
            }
            try (ResultSet rows = statement.executeQuery("SHOW PARTITIONS FROM " + tableName(table))) {
                while (rows.next()) {
                    partitions.add(new Partition(rows.getString("PartitionName"), null, rows.getString("PartitionKey"),
                            rows.getString("Range"), rows.getString("DistributionKey"), rows.getInt("Buckets")));
                }
            }
        }
        return new TableLayout(model, keys, indexes(connection, table), partitions);
    }

    @Override
    protected String columnType(ColumnDefinition column) {
        switch (column.getKind()) {
            case LARGEINT:
            case STRING:
            case JSON:
            case BITMAP:
            case HLL:
                return column.getKind().name();
            default:
                return super.columnType(column);
        }
    }

    @Override
    protected String createSuffix(TableDefinition definition, String keys) {
        TableDefinition.KeyModel model = definition.getKeyModel();
        if (model != TableDefinition.KeyModel.UNIQUE && model != TableDefinition.KeyModel.DUPLICATE) {
            throw new IllegalArgumentException("Doris 建表需指定 UNIQUE 或 DUPLICATE 键模型");
        }
        if (keys.isEmpty() || definition.getBuckets() == null || definition.getBuckets() < 1) {
            throw new IllegalArgumentException("Doris 需要键列和正整数桶数");
        }
        for (int i = 0; i < definition.getKeyColumns().size(); i++) {
            if (!definition.getColumns().get(i).getName().equals(definition.getKeyColumns().get(i))) {
                throw new IllegalArgumentException("Doris 键列必须按照字段顺序位于表头");
            }
        }
        return ") ENGINE=OLAP " + model.name() + " KEY (" + keys + ") DISTRIBUTED BY HASH ("
                + keys + ") BUCKETS " + definition.getBuckets();
    }

    @Override
    protected String renameTarget(NameIdentifier table, String name) {
        return " RENAME " + quote(name);
    }
}
