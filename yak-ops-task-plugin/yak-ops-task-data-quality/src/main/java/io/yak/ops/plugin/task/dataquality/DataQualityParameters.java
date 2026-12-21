package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.common.enums.DataQualityRuleFailureAction;
import io.yak.ops.plugin.task.api.enums.ResourceType;
import io.yak.ops.plugin.task.api.parameters.AbstractParameters;
import io.yak.ops.plugin.task.api.parameters.resource.ResourceParametersHelper;
import io.yak.ops.spi.enums.DbType;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonAlias;

import lombok.Data;

/** Frozen DATA_QUALITY task snapshot embedded in a Worker task definition. */
@Data
public class DataQualityParameters extends AbstractParameters {

    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 300;
    private static final int MAX_QUERY_TIMEOUT_SECONDS = 3600;

    private Long monitorId;
    private String monitorName;
    private String dimensionTableId;
    private String publishId;
    private Integer datasource;
    private String datasourceName;
    private String type;
    private String database;
    private String table;
    private String tableCnName;
    private String whereClause;
    private String owner;
    private String ruleFailureAction;
    private Integer queryTimeoutSeconds;
    private List<Rule> rules;

    @Override
    public boolean checkParameters() {
        if (monitorId == null || monitorId <= 0) {
            return false;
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
        if (!isBlank(ruleFailureAction) && DataQualityRuleFailureAction.fromCode(ruleFailureAction) == null) {
            return false;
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
            if (isBlank(rule.getRuleName())) {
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

    public boolean isEnabled(Rule rule) {
        return rule != null && !Boolean.FALSE.equals(rule.getEnabled());
    }

    public DataQualityRuleFailureAction failureAction() {
        DataQualityRuleFailureAction action = DataQualityRuleFailureAction.fromCode(ruleFailureAction);
        return action == null ? DataQualityRuleFailureAction.CONTINUE : action;
    }

    public int queryTimeoutSecondsOrDefault() {
        if (queryTimeoutSeconds == null || queryTimeoutSeconds <= 0) {
            return DEFAULT_QUERY_TIMEOUT_SECONDS;
        }
        return Math.min(queryTimeoutSeconds, MAX_QUERY_TIMEOUT_SECONDS);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Rule snapshot embedded in the task parameters and Worker report. */
    @Data
    public static class Rule {

        @JsonAlias("id")
        private Long ruleId;
        private String ruleName;
        private String templateCode;
        private String ruleType;
        private String ruleScope;
        private String qualityDimension;
        private String columnName;
        private String comparisonOperator;
        private BigDecimal threshold;
        private BigDecimal thresholdEnd;
        private List<String> enumValues;
        private String customSql;
        private Boolean enabled;
        private Integer sortOrder;
    }
}
