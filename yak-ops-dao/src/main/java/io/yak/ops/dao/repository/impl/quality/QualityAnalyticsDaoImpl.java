package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.mapper.QualityAnalyticsMapper;
import io.yak.ops.dao.model.QualityConfigGapRow;
import io.yak.ops.dao.model.QualityConfigSummaryRow;
import io.yak.ops.dao.model.QualityDimensionStatRow;
import io.yak.ops.dao.model.QualityExecutionTrendRow;
import io.yak.ops.dao.model.QualityOverviewSummaryRow;
import io.yak.ops.dao.model.QualityProblemOwnerRow;
import io.yak.ops.dao.model.QualityProblemRuleRow;
import io.yak.ops.dao.model.QualityProblemTableRow;
import io.yak.ops.dao.model.QualityTrendRow;
import io.yak.ops.dao.repository.quality.QualityAnalyticsDao;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Repository;

import lombok.NonNull;

@Repository
public class QualityAnalyticsDaoImpl implements QualityAnalyticsDao {

    private final QualityAnalyticsMapper mybatisMapper;

    public QualityAnalyticsDaoImpl(@NonNull QualityAnalyticsMapper mybatisMapper) {
        this.mybatisMapper = mybatisMapper;
    }

    @Override
    public QualityOverviewSummaryRow queryOverviewSummary(long projectCode, Integer datasourceId,
                                                          String dimensionTableId, LocalDate startDate,
                                                          LocalDate endDate) {
        return mybatisMapper.queryOverviewSummary(projectCode, datasourceId, dimensionTableId,
                startDate, endDate);
    }

    @Override
    public List<QualityDimensionStatRow> queryFieldStats(long projectCode, Integer datasourceId,
                                                         String dimensionTableId, LocalDate startDate,
                                                         LocalDate endDate) {
        return mybatisMapper.queryFieldStats(projectCode, datasourceId, dimensionTableId,
                startDate, endDate);
    }

    @Override
    public List<QualityDimensionStatRow> queryDimensionStats(long projectCode, Integer datasourceId,
                                                             String dimensionTableId, LocalDate startDate,
                                                             LocalDate endDate) {
        return mybatisMapper.queryDimensionStats(projectCode, datasourceId, dimensionTableId,
                startDate, endDate);
    }

    @Override
    public List<QualityTrendRow> queryDimensionTrend(long projectCode, Integer datasourceId,
                                                     String dimensionTableId, LocalDate startDate,
                                                     LocalDate endDate) {
        return mybatisMapper.queryDimensionTrend(projectCode, datasourceId, dimensionTableId,
                startDate, endDate);
    }

    @Override
    public List<QualityTrendRow> queryTrendStats(long projectCode, Integer datasourceId,
                                                 String dimensionTableId, LocalDate startDate,
                                                 LocalDate endDate) {
        return mybatisMapper.queryTrendStats(projectCode, datasourceId, dimensionTableId,
                startDate, endDate);
    }

    @Override
    public List<QualityExecutionTrendRow> queryExecutionTrendStats(long projectCode, Integer datasourceId,
                                                                   String dimensionTableId, LocalDate startDate,
                                                                   LocalDate endDate) {
        return mybatisMapper.queryExecutionTrendStats(projectCode, datasourceId, dimensionTableId,
                startDate, endDate);
    }

    @Override
    public List<QualityProblemTableRow> queryTopProblemTables(long projectCode, Integer datasourceId,
                                                              String dimensionTableId, LocalDate startDate,
                                                              LocalDate endDate, int limit) {
        return mybatisMapper.queryTopProblemTables(projectCode, datasourceId, dimensionTableId,
                startDate, endDate, limit);
    }

    @Override
    public List<QualityProblemOwnerRow> queryTopProblemOwners(long projectCode, Integer datasourceId,
                                                              String dimensionTableId, LocalDate startDate,
                                                              LocalDate endDate, int limit) {
        return mybatisMapper.queryTopProblemOwners(projectCode, datasourceId, dimensionTableId,
                startDate, endDate, limit);
    }

    @Override
    public List<QualityProblemRuleRow> queryProblemRules(long projectCode, Integer datasourceId,
                                                         String dimensionTableId, LocalDate startDate,
                                                         LocalDate endDate, int limit) {
        return mybatisMapper.queryProblemRules(projectCode, datasourceId, dimensionTableId,
                startDate, endDate, limit);
    }

    @Override
    public QualityConfigSummaryRow queryConfigSummary(long projectCode, Integer datasourceId) {
        return mybatisMapper.queryConfigSummary(projectCode, datasourceId);
    }

    @Override
    public Long countAlertMissingMonitors(long projectCode, Integer datasourceId) {
        return mybatisMapper.countAlertMissingMonitors(projectCode, datasourceId);
    }

    @Override
    public List<QualityConfigGapRow> queryConfigGapTables(long projectCode, Integer datasourceId, int limit) {
        return mybatisMapper.queryConfigGapTables(projectCode, datasourceId, limit);
    }
}
