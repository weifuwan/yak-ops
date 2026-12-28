package io.yak.ops.dao.mapper;

import io.yak.ops.dao.model.QualityConfigGapRow;
import io.yak.ops.dao.model.QualityConfigSummaryRow;
import io.yak.ops.dao.model.QualityDimensionStatRow;
import io.yak.ops.dao.model.QualityExecutionTrendRow;
import io.yak.ops.dao.model.QualityOverviewSummaryRow;
import io.yak.ops.dao.model.QualityProblemOwnerRow;
import io.yak.ops.dao.model.QualityProblemRuleRow;
import io.yak.ops.dao.model.QualityProblemTableRow;
import io.yak.ops.dao.model.QualityTrendRow;

import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;

/** Read-only analytics over quality results and published modeling tables. */
public interface QualityAnalyticsMapper {

    QualityOverviewSummaryRow queryOverviewSummary(@Param("projectCode") long projectCode,
                                                   @Param("datasourceId") Integer datasourceId,
                                                   @Param("dimensionTableId") String dimensionTableId,
                                                   @Param("startDate") LocalDate startDate,
                                                   @Param("endDate") LocalDate endDate);

    List<QualityDimensionStatRow> queryFieldStats(@Param("projectCode") long projectCode,
                                                  @Param("datasourceId") Integer datasourceId,
                                                  @Param("dimensionTableId") String dimensionTableId,
                                                  @Param("startDate") LocalDate startDate,
                                                  @Param("endDate") LocalDate endDate);

    List<QualityDimensionStatRow> queryDimensionStats(@Param("projectCode") long projectCode,
                                                      @Param("datasourceId") Integer datasourceId,
                                                      @Param("dimensionTableId") String dimensionTableId,
                                                      @Param("startDate") LocalDate startDate,
                                                      @Param("endDate") LocalDate endDate);

    List<QualityTrendRow> queryDimensionTrend(@Param("projectCode") long projectCode,
                                              @Param("datasourceId") Integer datasourceId,
                                              @Param("dimensionTableId") String dimensionTableId,
                                              @Param("startDate") LocalDate startDate,
                                              @Param("endDate") LocalDate endDate);

    List<QualityTrendRow> queryTrendStats(@Param("projectCode") long projectCode,
                                          @Param("datasourceId") Integer datasourceId,
                                          @Param("dimensionTableId") String dimensionTableId,
                                          @Param("startDate") LocalDate startDate,
                                          @Param("endDate") LocalDate endDate);

    List<QualityExecutionTrendRow> queryExecutionTrendStats(@Param("projectCode") long projectCode,
                                                            @Param("datasourceId") Integer datasourceId,
                                                            @Param("dimensionTableId") String dimensionTableId,
                                                            @Param("startDate") LocalDate startDate,
                                                            @Param("endDate") LocalDate endDate);

    List<QualityProblemTableRow> queryTopProblemTables(@Param("projectCode") long projectCode,
                                                       @Param("datasourceId") Integer datasourceId,
                                                       @Param("dimensionTableId") String dimensionTableId,
                                                       @Param("startDate") LocalDate startDate,
                                                       @Param("endDate") LocalDate endDate,
                                                       @Param("limit") int limit);

    List<QualityProblemOwnerRow> queryTopProblemOwners(@Param("projectCode") long projectCode,
                                                       @Param("datasourceId") Integer datasourceId,
                                                       @Param("dimensionTableId") String dimensionTableId,
                                                       @Param("startDate") LocalDate startDate,
                                                       @Param("endDate") LocalDate endDate,
                                                       @Param("limit") int limit);

    List<QualityProblemRuleRow> queryProblemRules(@Param("projectCode") long projectCode,
                                                  @Param("datasourceId") Integer datasourceId,
                                                  @Param("dimensionTableId") String dimensionTableId,
                                                  @Param("startDate") LocalDate startDate,
                                                  @Param("endDate") LocalDate endDate,
                                                  @Param("limit") int limit);

    @InterceptorIgnore(tenantLine = "1")
    QualityConfigSummaryRow queryConfigSummary(@Param("projectCode") long projectCode,
                                               @Param("datasourceId") Integer datasourceId);

    @InterceptorIgnore(tenantLine = "1")
    Long countAlertMissingMonitors(@Param("projectCode") long projectCode,
                                   @Param("datasourceId") Integer datasourceId);

    @InterceptorIgnore(tenantLine = "1")
    List<QualityConfigGapRow> queryConfigGapTables(@Param("projectCode") long projectCode,
                                                   @Param("datasourceId") Integer datasourceId,
                                                   @Param("limit") int limit);
}
