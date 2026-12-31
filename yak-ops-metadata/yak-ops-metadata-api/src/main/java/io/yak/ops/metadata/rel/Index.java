package io.yak.ops.metadata.rel;

import java.util.List;

public interface Index {

    String name();

    List<String> columnNames();

    boolean unique();
}
