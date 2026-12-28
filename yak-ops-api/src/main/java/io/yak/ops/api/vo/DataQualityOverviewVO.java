package io.yak.ops.api.vo;

import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityExecutionStatus;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class DataQualityOverviewVO {

    private Long ruleCount;
    private Long enabledRuleCount;
    private Long monitorCount;
    private Long executionCount;
    private Long activeExecutionCount;
    private Long passedExecutionCount;
    private Long orangeExecutionCount;
    private Long redExecutionCount;
    private Long checkFailedExecutionCount;

    private Long publishedTableCount;
    private Long configuredTableCount;
    private Long enabledRuleTableCount;
    private Long checkedTableCount;
    private Long problemTableCount;
    private Long strongProblemTableCount;
    private Long weakProblemTableCount;
    private BigDecimal passRate;
    private Long detectedRuleCount;
    private Long passedRuleCount;
    private Long orangeRuleCount;
    private Long redRuleCount;
    private Long checkFailedRuleCount;
    private Long strongProblemCount;
    private Long weakProblemCount;
    private Long strongRedRuleCount;
    private Long strongOrangeRuleCount;
    private Long strongCheckFailedRuleCount;
    private Long weakRedRuleCount;
    private Long weakOrangeRuleCount;
    private Long weakCheckFailedRuleCount;

    private Long unconfiguredTableCount;
    private Long unenabledRuleTableCount;
    private Long monitorMissingTableCount;
    private Long alertMissingMonitorCount;

    private List<DataQualityExecutionVO> recentExecutions = new ArrayList<>();
    private List<DataQualityExecutionVO> recentProblems = new ArrayList<>();
    private List<DimensionStat> dimensions = new ArrayList<>();
    private List<FieldStat> fieldStats = new ArrayList<>();
    private List<DimensionTrendPoint> dimensionTrend = new ArrayList<>();
    private List<TrendPoint> trend = new ArrayList<>();
    private List<ExecutionTrendPoint> executionTrend = new ArrayList<>();
    private List<TopProblemTable> topProblemTables = new ArrayList<>();
    private List<TopProblemOwner> topProblemOwners = new ArrayList<>();
    private List<ProblemRule> problemRules = new ArrayList<>();
    private List<ConfigGap> configGaps = new ArrayList<>();

    @Data
    public static class FieldStat {

        private String fieldName;
        private String qualityDimension;
        private Long detectedCount;
        private Long passedCount;
    }

    @Data
    public static class DimensionTrendPoint {

        private String qualityDimension;
        private String businessDate;
        private Long totalCount;
        private Long passedCount;
    }

    @Data
    public static class DimensionStat {

        private String qualityDimension;
        private String qualityDimensionLabel;
        private Long detectedCount;
        private Long passedCount;
        private Long problemCount;
        private BigDecimal passRate;
    }

    @Data
    public static class ExecutionTrendPoint {

        private String businessDate;
        private DataQualityExecutionStatus executionStatus;
        private Long executionCount;
    }

    @Data
    public static class TrendPoint {

        private String businessDate;
        private Long totalCount;
        private Long passedCount;
        private Long orangeCount;
        private Long redCount;
        private Long checkFailedCount;
    }

    @Data
    public static class TopProblemTable {

        private String dimensionTableId;
        private String tableName;
        private String tableCnName;
        private String datasourceName;
        private String databaseName;
        private Long problemRuleCount;
        private Long strongProblemRuleCount;
    }

    @Data
    public static class TopProblemOwner {

        private String ownerName;
        private Long problemRuleCount;
        private Long blockRuleCount;
        private Long checkedRuleCount;
        private Long problemTableCount;
    }

    @Data
    public static class ProblemRule {

        private Long ruleId;
        private String ruleName;
        private String templateName;
        private DataQualityRuleScope ruleScope;
        private DataQualityQualityDimension qualityDimension;
        private String qualityDimensionLabel;
        private DataQualitySeverity severity;
        private String fieldName;
        private String ownerName;
        private DataQualityCheckResult checkResult;
        private String metricValue;
        private String resultMessage;
        private String businessDate;
    }

    @Data
    public static class ConfigGap {

        private String dimensionTableId;
        private String tableName;
        private String tableCnName;
        private String tableOwner;
        private Integer datasourceId;
        private String datasourceName;
        private String databaseName;
        private Long ruleCount;
        private Long enabledRuleCount;
        private Boolean monitorMissing;
        private Long alertMissingMonitorCount;
    }
}
