package io.yak.ops.datasource2.connector;

import java.util.Objects;

/** Describes a setting without carrying the user's value. */
public final class PropertyEntry {

    private final String key;
    private final boolean required;
    private final boolean sensitive;
    private final String defaultValue;

    public PropertyEntry(String key, boolean required, boolean sensitive) {
        this(key, required, sensitive, null);
    }

    public PropertyEntry(String key, String defaultValue) {
        this(key, false, false, Objects.requireNonNull(defaultValue, "defaultValue"));
    }

    private PropertyEntry(String key, boolean required, boolean sensitive, String defaultValue) {
        this.key = Objects.requireNonNull(key, "key");
        this.required = required;
        this.sensitive = sensitive;
        this.defaultValue = defaultValue;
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

    public String defaultValue() {
        return defaultValue;
    }
}
