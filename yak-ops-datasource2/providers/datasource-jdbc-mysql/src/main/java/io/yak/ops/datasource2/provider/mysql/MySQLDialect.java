package io.yak.ops.datasource2.provider.mysql;

import io.yak.ops.datasource2.provider.jdbc.operation.JdbcDialect;
import io.yak.ops.meta.api.Capability;
import io.yak.ops.meta.api.NameIdentifier;
import io.yak.ops.meta.api.rel.ColumnDefinition;
import io.yak.ops.meta.api.rel.Index;
import io.yak.ops.meta.api.rel.Partition;
import io.yak.ops.meta.api.rel.TableDefinition;
import io.yak.ops.meta.api.rel.TableLayout;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

public final class MySQLDialect extends JdbcDialect {

    private static final String PARTITIONS = "SELECT TABLE_SCHEMA, TABLE_NAME, PARTITION_NAME, PARTITION_METHOD, "
            + "PARTITION_EXPRESSION, PARTITION_DESCRIPTION FROM information_schema.PARTITIONS "
            + "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? AND PARTITION_NAME IS NOT NULL "
            + "ORDER BY PARTITION_ORDINAL_POSITION";

    public MySQLDialect() {
        super(Capability.PRIMARY_KEYS);
    }

    @Override
    public TableLayout layout(Connection connection, NameIdentifier table, String engine) throws SQLException {
        List<Index> indexes = indexes(connection, table);
        List<String> keys = indexes.stream().filter(index -> "PRIMARY".equalsIgnoreCase(index.getName()))
                .sorted(Comparator.comparingInt(Index::getPosition)).map(Index::getColumn).collect(Collectors.toList());
        List<Partition> partitions = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(PARTITIONS)) {
            statement.setString(1, table.getNamespace().last());
            statement.setString(2, table.getName());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (table.getNamespace().last().equals(rows.getString(1)) && table.getName().equals(rows.getString(2))) {
                        partitions.add(new Partition(rows.getString(3), rows.getString(4), rows.getString(5),
                                rows.getString(6), null, null));
                    }
                }
            }
        }
        return new TableLayout(keys.isEmpty() ? null : "PRIMARY", keys, indexes, partitions);
    }

    @Override
    protected String columnType(ColumnDefinition column) {
        switch (column.getKind()) {
            case STRING:
                return "TEXT";
            case MEDIUMINT:
            case TIMESTAMP:
            case TIME:
            case JSON:
            case YEAR:
                return column.getKind().name();
            default:
                return super.columnType(column);
        }
    }

    @Override
    protected String createSuffix(TableDefinition definition, String keys) {
        if (definition.getBuckets() != null) {
            throw new UnsupportedOperationException("MySQL 不支持分桶");
        }
        if (keys.isEmpty() && definition.getKeyModel() == TableDefinition.KeyModel.NONE) {
            return ")";
        }
        if (keys.isEmpty() || definition.getKeyModel() != TableDefinition.KeyModel.PRIMARY) {
            throw new IllegalArgumentException("请指定有效的 MySQL 主键");
        }
        return ", PRIMARY KEY (" + keys + "))";
    }

    @Override
    protected String renameTarget(NameIdentifier table, String name) {
        return " RENAME TO " + quote(table.getNamespace().last()) + "." + quote(name);
    }
}
