package io.yak.ops.api.dto.dataquality;

import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleFailureAction;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.common.enums.DataQualityRunMode;
import io.yak.ops.common.enums.WarningType;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import lombok.Data;

/** Monitor definition create/update payload. */
@Data
public class DataQualityMonitorRequest {

    private String monitorName;
    private String description;
    private String dimensionTableId;
    private String whereClause;
    private String owner;
    private Boolean enabled;
    private Integer expectedRevision;
    private List<Rule> rules;
    private Settings settings;

    @Data
    public static class Rule {

        private Long templateId;
        private String templateCode;
        private String ruleName;
        private DataQualityRuleType ruleType;
        private DataQualityRuleScope ruleScope;
        private String qualityDimension;
        private String columnName;
        private DataQualityComparisonOperator comparisonOperator;
        private BigDecimal threshold;
        private BigDecimal thresholdEnd;
        private List<String> enumValues;
        private String customSql;
        private Boolean enabled;
        private Integer sortOrder;
    }

    @Data
    public static class Settings {

        private DataQualityRunMode runMode;
        private String cronExpression;
        private Date scheduleStartTime;
        private Date scheduleEndTime;
        private String scheduleTimezone;
        private DataQualityRuleFailureAction ruleFailureAction;
        private WarningType warningType;
        private Integer warningGroupId;
        private String workerGroup;
        private String tenantCode;
    }
}
