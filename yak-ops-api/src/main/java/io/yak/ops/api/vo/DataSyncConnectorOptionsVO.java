package io.yak.ops.api.vo;

import java.util.List;

import lombok.Builder;
import lombok.Data;

/** Connector-specific parameter schema exposed to the data-sync editor. */
@Data
@Builder
public class DataSyncConnectorOptionsVO {
    private String direction;
    private String dbType;
    private String connectorType;
    private List<Option> options;
    private List<String> customOptionPrefixes;

    @Data
    @Builder
    public static class Option {
        private String key;
        private String label;
        private String description;
        private String type;
        private Object defaultValue;
        private Number min;
        private Number max;
        private String suffix;
        private String placeholder;
        private String group;
        private String groupLabel;
        private boolean required;
        private boolean advanced;
    }
}
