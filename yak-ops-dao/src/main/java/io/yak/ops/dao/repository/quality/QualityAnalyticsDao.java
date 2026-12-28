package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.model.QualityConfigGapRow;
import io.yak.ops.dao.model.QualityConfigSummaryRow;
import io.yak.ops.dao.model.QualityDimensionStatRow;
import io.yak.ops.dao.model.QualityExecutionTrendRow;
import io.yak.ops.dao.model.QualityOverviewSummaryRow;
import io.yak.ops.dao.model.QualityProblemOwnerRow;
import io.yak.ops.dao.model.QualityProblemRuleRow;
import io.yak.ops.dao.model.QualityProblemTableRow;
import io.yak.ops.dao.model.QualityTrendRow;

import java.time.LocalDate;
import java.util.List;

/** Read-only analytics queries for the quality dashboard and table report. */
public interface QualityAnalyticsDao {

    QualityOverviewSummaryRow queryOverviewSummary(long projectCode, Integer datasourceId,
                                                   String dimensionTableId, LocalDate startDate,
                                                   LocalDate endDate);

    List<QualityDimensionStatRow> queryFieldStats(long projectCode, Integer datasourceId,
                                                  String dimensionTableId, LocalDate startDate,
                                                  LocalDate endDate);

    List<QualityDimensionStatRow> queryDimensionStats(long projectCode, Integer datasourceId,
                                                      String dimensionTableId, LocalDate startDate,
                                                      LocalDate endDate);

    List<QualityTrendRow> queryDimensionTrend(long projectCode, Integer datasourceId,
                                              String dimensionTableId, LocalDate startDate,
                                              LocalDate endDate);

    List<QualityTrendRow> queryTrendStats(long projectCode, Integer datasourceId,
                                          String dimensionTableId, LocalDate startDate,
                                          LocalDate endDate);

    List<QualityExecutionTrendRow> queryExecutionTrendStats(long projectCode, Integer datasourceId,
                                                            String dimensionTableId, LocalDate startDate,
                                                            LocalDate endDate);

    List<QualityProblemTableRow> queryTopProblemTables(long projectCode, Integer datasourceId,
                                                       String dimensionTableId, LocalDate startDate,
                                                       LocalDate endDate, int limit);

    List<QualityProblemOwnerRow> queryTopProblemOwners(long projectCode, Integer datasourceId,
                                                       String dimensionTableId, LocalDate startDate,
                                                       LocalDate endDate, int limit);

    List<QualityProblemRuleRow> queryProblemRules(long projectCode, Integer datasourceId,
                                                  String dimensionTableId, LocalDate startDate,
                                                  LocalDate endDate, int limit);

    QualityConfigSummaryRow queryConfigSummary(long projectCode, Integer datasourceId);

    Long countAlertMissingMonitors(long projectCode, Integer datasourceId);

    List<QualityConfigGapRow> queryConfigGapTables(long projectCode, Integer datasourceId, int limit);
}
