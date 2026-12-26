package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.mapper.QualityRuleExecutionMapper;
import io.yak.ops.dao.model.QualityRuleExecutionRow;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class QualityRuleExecutionDaoImpl extends BaseDao<QualityRuleExecutionPO, QualityRuleExecutionMapper>
        implements
            QualityRuleExecutionDao {

    public QualityRuleExecutionDaoImpl(@NonNull QualityRuleExecutionMapper mapper) {
        super(mapper);
    }

    @Override
    public List<QualityRuleExecutionPO> queryByExecutionId(long executionId) {
        return mybatisMapper.selectList(new QueryWrapper<QualityRuleExecutionPO>()
                .eq("execution_id", executionId)
                .orderByAsc("id"));
    }

    @Override
    public int deleteByExecutionId(long executionId) {
        return mybatisMapper.delete(new QueryWrapper<QualityRuleExecutionPO>()
                .eq("execution_id", executionId));
    }

    @Override
    public void insertBatch(List<QualityRuleExecutionPO> rows) {
        if (rows == null) {
            return;
        }
        for (QualityRuleExecutionPO row : rows) {
            mybatisMapper.insert(row);
        }
    }

    @Override
    public Map<Long, Integer> countUnhandledByExecutionIds(long projectCode, List<Long> executionIds) {
        Map<Long, Integer> result = new HashMap<>();
        if (executionIds == null || executionIds.isEmpty()) {
            return result;
        }
        QueryWrapper<QualityRuleExecutionPO> wrapper = new QueryWrapper<>();
        wrapper.select("execution_id", "COUNT(*) AS unhandled_count")
                .eq("project_code", projectCode)
                .in("execution_id", executionIds)
                .eq("handle_status", "UNHANDLED")
                .groupBy("execution_id");
        List<Map<String, Object>> rows = mybatisMapper.selectMaps(wrapper);
        for (Map<String, Object> row : rows) {
            Object executionIdValue = findValue(row, "execution_id");
            Object countValue = findValue(row, "unhandled_count");
            if (executionIdValue instanceof Number && countValue instanceof Number) {
                result.put(((Number) executionIdValue).longValue(), ((Number) countValue).intValue());
            }
        }
        return result;
    }

    private static Object findValue(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    @Override
    public IPage<QualityRuleExecutionRow> queryRuleExecutionPage(Page<QualityRuleExecutionRow> page,
                                                                 long projectCode, Long ruleId, Long monitorId,
                                                                 String dimensionTableId, Integer datasourceId,
                                                                 String ruleKeywordLike, Long ruleKeywordId,
                                                                 String tableKeywordLike, String templateCode,
                                                                 String qualityDimension, String checkResult,
                                                                 String issueDisposition, String handleStatus,
                                                                 Boolean problemOnly,
                                                                 String severity, String ruleScope, Long tagId,
                                                                 Date startTime, Date endTime) {
        return mybatisMapper.queryRuleExecutionPage(page, projectCode, ruleId, monitorId, dimensionTableId,
                datasourceId, ruleKeywordLike, ruleKeywordId, tableKeywordLike, templateCode,
                qualityDimension, checkResult, issueDisposition, handleStatus, problemOnly, severity, ruleScope,
                tagId, startTime, endTime);
    }

    @Override
    public List<String> queryRecentMetricValues(long projectCode, long ruleId, Date businessDate, int limit) {
        return mybatisMapper.queryRecentMetricValues(projectCode, ruleId, businessDate, limit);
    }
}
