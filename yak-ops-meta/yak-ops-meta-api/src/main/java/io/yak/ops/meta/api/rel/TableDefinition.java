package io.yak.ops.meta.api.rel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import lombok.Value;

/** keyColumns 对应 MySQL 主键或 Doris 模型键，桶数只用于 Doris。 */
@Value
public class TableDefinition {

    public enum KeyModel {
        NONE, PRIMARY, DUPLICATE, UNIQUE
    }

    List<ColumnDefinition> columns;
    KeyModel keyModel;
    List<String> keyColumns;
    Integer buckets;

    public TableDefinition(List<ColumnDefinition> columns, KeyModel keyModel, List<String> keyColumns, Integer buckets) {
        this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
        this.keyModel = keyModel;
        this.keyColumns = Collections.unmodifiableList(new ArrayList<>(keyColumns));
        this.buckets = buckets;
    }
}
