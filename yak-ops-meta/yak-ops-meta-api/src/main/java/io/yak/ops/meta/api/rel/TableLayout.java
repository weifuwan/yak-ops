package io.yak.ops.meta.api.rel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import lombok.Value;

@Value
public class TableLayout {

    public static final TableLayout EMPTY = new TableLayout(null, Collections.emptyList(),
            Collections.emptyList(), Collections.emptyList());

    String keyModel;
    List<String> keyColumns;
    List<Index> indexes;
    List<Partition> partitions;

    public TableLayout(String keyModel, List<String> keyColumns, List<Index> indexes, List<Partition> partitions) {
        this.keyModel = keyModel;
        this.keyColumns = Collections.unmodifiableList(new ArrayList<>(keyColumns));
        this.indexes = Collections.unmodifiableList(new ArrayList<>(indexes));
        this.partitions = Collections.unmodifiableList(new ArrayList<>(partitions));
    }

    public List<String> getPrimaryKey() {
        return "PRIMARY".equals(keyModel) ? keyColumns : Collections.emptyList();
    }
}
