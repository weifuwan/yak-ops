package io.yak.ops.dao.mapper;

import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.model.QualityRuleExecutionRow;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;

public interface QualityRuleExecutionMapper extends BaseMapper<QualityRuleExecutionPO> {

    IPage<QualityRuleExecutionRow> queryRuleExecutionPage(IPage<QualityRuleExecutionRow> page,
                                                          @Param("projectCode") long projectCode,
                                                          @Param("ruleId") Long ruleId,
                                                          @Param("monitorId") Long monitorId,
                                                          @Param("dimensionTableId") String dimensionTableId,
                                                          @Param("datasourceId") Integer datasourceId,
                                                          @Param("ruleKeywordLike") String ruleKeywordLike,
                                                          @Param("ruleKeywordId") Long ruleKeywordId,
                                                          @Param("tableKeywordLike") String tableKeywordLike,
                                                          @Param("templateCode") String templateCode,
                                                          @Param("qualityDimension") String qualityDimension,
                                                          @Param("checkResult") String checkResult,
                                                          @Param("issueDisposition") String issueDisposition,
                                                          @Param("handleStatus") String handleStatus,
                                                          @Param("problemOnly") Boolean problemOnly,
                                                          @Param("severity") String severity,
                                                          @Param("ruleScope") String ruleScope,
                                                          @Param("tagId") Long tagId,
                                                          @Param("startTime") Date startTime,
                                                          @Param("endTime") Date endTime);

    @Select("SELECT COALESCE(re.raw_metric_value, re.metric_value) "
            + "FROM t_yak_ops_quality_rule_execution re "
            + "JOIN t_yak_ops_quality_execution e "
            + "  ON e.id = re.execution_id AND e.project_code = re.project_code "
            + "WHERE re.project_code = #{projectCode} AND re.rule_id = #{ruleId} "
            + "  AND e.business_date = #{businessDate} "
            + "  AND e.execution_status IN ('SUCCESS', 'FAILED', 'CANCELED') "
            + "  AND re.check_result IN ('PASSED', 'ORANGE', 'RED', 'CHECK_FAILED') "
            + "  AND COALESCE(re.raw_metric_value, re.metric_value) IS NOT NULL "
            + "ORDER BY COALESCE(re.finished_at, re.create_time) DESC, re.id DESC LIMIT #{limit}")
    List<String> queryRecentMetricValues(@Param("projectCode") long projectCode,
                                         @Param("ruleId") long ruleId,
                                         @Param("businessDate") Date businessDate,
                                         @Param("limit") int limit);
}
