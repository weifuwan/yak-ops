package io.yak.ops.plugin.task.datasync.connector;

/** Metadata for one user-configurable native Flink CDC connector option. */
public final class ConnectorOption {
    private final String key;
    private final String label;
    private final String description;
    private final ConnectorOptionType type;
    private final Object defaultValue;
    private final Number min;
    private final Number max;
    private final String suffix;
    private final String placeholder;
    private final String group;
    private final String groupLabel;
    private final boolean required;
    private final boolean advanced;

    private ConnectorOption(Builder builder) {
        key = builder.key;
        label = builder.label;
        description = builder.description;
        type = builder.type;
        defaultValue = builder.defaultValue;
        min = builder.min;
        max = builder.max;
        suffix = builder.suffix;
        placeholder = builder.placeholder;
        group = builder.group;
        groupLabel = builder.groupLabel;
        required = builder.required;
        advanced = builder.advanced;
    }

    public static Builder builder(String key, String label) { return new Builder(key, label); }
    public String getKey() { return key; }
    public String getLabel() { return label; }
    public String getDescription() { return description; }
    public ConnectorOptionType getType() { return type; }
    public Object getDefaultValue() { return defaultValue; }
    public Number getMin() { return min; }
    public Number getMax() { return max; }
    public String getSuffix() { return suffix; }
    public String getPlaceholder() { return placeholder; }
    public String getGroup() { return group; }
    public String getGroupLabel() { return groupLabel; }
    public boolean isRequired() { return required; }
    public boolean isAdvanced() { return advanced; }

    public static final class Builder {
        private final String key;
        private final String label;
        private String description = "";
        private ConnectorOptionType type = ConnectorOptionType.STRING;
        private Object defaultValue;
        private Number min;
        private Number max;
        private String suffix;
        private String placeholder;
        private String group = "general";
        private String groupLabel = "通用";
        private boolean required;
        private boolean advanced = true;

        private Builder(String key, String label) {
            if (key == null || key.trim().isEmpty() || label == null || label.trim().isEmpty()) {
                throw new IllegalArgumentException("Connector option key and label are required");
            }
            this.key = key;
            this.label = label;
        }
        public Builder description(String value) { description = value; return this; }
        public Builder type(ConnectorOptionType value) { type = value; return this; }
        public Builder defaultValue(Object value) { defaultValue = value; return this; }
        public Builder min(Number value) { min = value; return this; }
        public Builder max(Number value) { max = value; return this; }
        public Builder suffix(String value) { suffix = value; return this; }
        public Builder placeholder(String value) { placeholder = value; return this; }
        public Builder group(String key, String label) { group = key; groupLabel = label; return this; }
        public Builder required(boolean value) { required = value; return this; }
        public Builder advanced(boolean value) { advanced = value; return this; }
        public ConnectorOption build() {
            if (type == null) throw new IllegalArgumentException("Connector option type is required");
            return new ConnectorOption(this);
        }
    }
}
