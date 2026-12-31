package io.yak.ops.meta.api.rel;

import java.util.Objects;

import lombok.Value;

@Value
public class TableChange {

    public enum Action {
        ADD_COLUMN, DROP_COLUMN, RENAME_TABLE
    }

    Action action;
    String name;
    ColumnDefinition column;

    private TableChange(Action action, String name, ColumnDefinition column) {
        this.action = action;
        this.name = name;
        this.column = column;
    }

    public static TableChange addColumn(ColumnDefinition column) {
        return new TableChange(Action.ADD_COLUMN, null, Objects.requireNonNull(column, "column"));
    }

    public static TableChange dropColumn(String name) {
        return new TableChange(Action.DROP_COLUMN, name, null);
    }

    public static TableChange renameTable(String name) {
        return new TableChange(Action.RENAME_TABLE, name, null);
    }
}
