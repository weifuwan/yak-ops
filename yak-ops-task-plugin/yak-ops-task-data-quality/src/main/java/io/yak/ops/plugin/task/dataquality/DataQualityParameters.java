package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityThresholdLevel;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.AbstractParameters;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;
import io.yak.ops.spi.enums.DbType;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnore;

import lombok.Data;

/** Frozen DATA_QUALITY execution snapshot sent to the Worker. */
@Data
public class DataQualityParameters extends AbstractParameters {

    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 300;
    private static final int MAX_QUERY_TIMEOUT_SECONDS = 3600;

    private Long monitorId;
    private String monitorName;
    private String executionNo;
    private String dimensionTableId;
    private String publishId;
    private Integer datasource;
    private String datasourceName;
    private String type;
    private String database;
    private String table;
    private String tableCnName;
    private String businessDate;
    private String whereClause;
    private String owner;
    private Integer queryTimeoutSeconds;
    private Boolean enforceBlocking;
    private List<String> blockPolicy;
    private List<String> alertPolicy;
    private List<CompareDataset> compareDatasets;
    private List<Rule> rules;

    @Override
    public boolean checkParameters() {
        if (monitorId == null || monitorId <= 0) {
            return false;
        }
        if (isReferenceOnly()) {
            return true;
        }
        if (datasource == null || datasource <= 0 || isBlank(type) || isBlank(table)) {
            return false;
        }
        try {
            DbType.valueOf(type.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalidType) {
            return false;
        }
        if (queryTimeoutSeconds != null
                && (queryTimeoutSeconds <= 0 || queryTimeoutSeconds > MAX_QUERY_TIMEOUT_SECONDS)) {
            return false;
        }
        if (!isBlank(businessDate)) {
            try {
                LocalDate.parse(businessDate.trim());
            } catch (DateTimeParseException invalidDate) {
                return false;
            }
        }
        if (rules == null || rules.isEmpty()) {
            return false;
        }
        DataQualitySqlCompiler compiler = new DataQualitySqlCompiler();
        int enabledRules = 0;
        for (Rule rule : rules) {
            if (!isEnabled(rule)) {
                continue;
            }
            if (isBlank(rule.getRuleName()) || isBlank(rule.getTemplateCode())) {
                return false;
            }
            try {
                compiler.compile(this, rule);
            } catch (IllegalArgumentException invalidRule) {
                return false;
            }
            enabledRules++;
        }
        return enabledRules > 0;
    }

    @Override
    public ResourceParametersHelper getResources() {
        ResourceParametersHelper resources = super.getResources();
        if (datasource != null && datasource > 0) {
            resources.put(ResourceType.DATASOURCE, datasource);
        }
        return resources;
    }

    @JsonIgnore
    public boolean isReferenceOnly() {
        return (rules == null || rules.isEmpty()) && (datasource == null || datasource <= 0)
                && isBlank(type) && isBlank(table);
    }

    @JsonIgnore
    public boolean isEnabled(Rule rule) {
        return rule != null && !Boolean.FALSE.equals(rule.getEnabled());
    }

    @JsonIgnore
    public int queryTimeoutSecondsOrDefault() {
        if (queryTimeoutSeconds == null || queryTimeoutSeconds <= 0) {
            return DEFAULT_QUERY_TIMEOUT_SECONDS;
        }
        return Math.min(queryTimeoutSeconds, MAX_QUERY_TIMEOUT_SECONDS);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Rule snapshot embedded in the execution snapshot and Worker report. */
    @Data
    public static class Rule {

        private Long ruleId;
        private String ruleName;
        private String templateCode;
        private String templateName;
        private String ruleScope;
        private String qualityDimension;
        private String severity;
        private String compareMode;
        private Integer baselineDays;
        private String baselineValue;
        private String baselineDate;
        private Boolean baselineMissing;
        private String fieldName;
        private String owner;
        private List<Threshold> thresholds;
        private Map<String, Object> params;
        private String thresholdSummary;
        private Boolean enabled;
    }

    /** Frozen compare dataset reference used by compare templates. */
    @Data
    public static class CompareDataset {

        private String compareName;
        private String dimensionTableId;
        private String publishId;
        private String database;
        private String table;
        private String filterCondition;
    }

    /** One threshold grade condition evaluated from highest severity. */
    @Data
    public static class Threshold {

        @JsonAlias("level")
        private DataQualityThresholdLevel level;
        @JsonAlias("operator")
        private DataQualityComparisonOperator operator;
        private String value;
    }
}
