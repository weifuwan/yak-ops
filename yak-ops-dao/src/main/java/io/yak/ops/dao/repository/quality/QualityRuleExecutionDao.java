package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.model.QualityRuleExecutionRow;
import io.yak.ops.dao.repository.IDao;

import java.util.Date;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface QualityRuleExecutionDao extends IDao<QualityRuleExecutionPO> {

    List<QualityRuleExecutionPO> queryByExecutionId(long executionId);

    int deleteByExecutionId(long executionId);

    void insertBatch(List<QualityRuleExecutionPO> rows);

    Map<Long, Integer> countUnhandledByExecutionIds(long projectCode, List<Long> executionIds);

    IPage<QualityRuleExecutionRow> queryRuleExecutionPage(Page<QualityRuleExecutionRow> page, long projectCode,
                                                          Long ruleId, Long monitorId, String dimensionTableId,
                                                          Integer datasourceId, String ruleKeywordLike,
                                                          Long ruleKeywordId, String tableKeywordLike,
                                                          String templateCode, String qualityDimension,
                                                          String checkResult, String issueDisposition,
                                                          String handleStatus, Boolean problemOnly,
                                                          String severity, String ruleScope, Long tagId,
                                                          Date startTime, Date endTime);

    List<String> queryRecentMetricValues(long projectCode, long ruleId, Date businessDate, int limit);
}
