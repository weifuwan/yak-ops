package io.yak.ops.datasource2.connector;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class BasePropertiesMetadata implements PropertiesMetadata {

    private final List<PropertyEntry> entries;

    public BasePropertiesMetadata(PropertyEntry... entries) {
        this.entries = Collections.unmodifiableList(Arrays.asList(entries.clone()));
    }

    @Override
    public List<PropertyEntry> entries() {
        return entries;
    }
}
