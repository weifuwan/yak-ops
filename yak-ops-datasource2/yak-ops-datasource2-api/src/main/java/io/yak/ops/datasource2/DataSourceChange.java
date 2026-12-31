package io.yak.ops.datasource2;

import java.util.Map;
import java.util.Set;

/** An update applies to the specified version of an existing registration. */
public interface DataSourceChange {

    long expectedVersion();

    Map<String, String> updatedProperties();

    Set<String> removedProperties();
}
