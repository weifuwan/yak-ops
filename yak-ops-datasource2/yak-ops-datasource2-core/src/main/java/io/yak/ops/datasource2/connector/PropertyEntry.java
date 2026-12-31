package io.yak.ops.datasource2.connector;

import java.util.Objects;

/** Describes a setting without carrying its value. */
public final class PropertyEntry {

    private final String key;
    private final boolean required;
    private final boolean sensitive;

    public PropertyEntry(String key, boolean required, boolean sensitive) {
        this.key = Objects.requireNonNull(key, "key");
        this.required = required;
        this.sensitive = sensitive;
    }

    public String key() {
        return key;
    }

    public boolean required() {
        return required;
    }

    public boolean sensitive() {
        return sensitive;
    }
}
