package io.yak.ops.meta.api.rel;

import io.yak.ops.meta.api.NameIdentifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import lombok.Value;

@Value
public class Table {

    NameIdentifier identifier;
    String tableType;
    String engine;
    String comment;
    List<Column> columns;

    public Table(NameIdentifier identifier, String tableType, String engine, String comment, List<Column> columns) {
        this.identifier = identifier;
        this.tableType = tableType;
        this.engine = engine;
        this.comment = comment;
        this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
    }
}
