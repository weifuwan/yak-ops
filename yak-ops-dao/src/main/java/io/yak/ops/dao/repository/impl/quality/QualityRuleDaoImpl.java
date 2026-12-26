package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityMonitorRulePO;
import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.mapper.QualityMonitorRuleMapper;
import io.yak.ops.dao.mapper.QualityRuleMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityRuleDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class QualityRuleDaoImpl extends BaseDao<QualityRulePO, QualityRuleMapper> implements QualityRuleDao {

    private final QualityMonitorRuleMapper monitorRuleMapper;

    public QualityRuleDaoImpl(@NonNull QualityRuleMapper mapper,
                              @NonNull QualityMonitorRuleMapper monitorRuleMapper) {
        super(mapper);
        this.monitorRuleMapper = monitorRuleMapper;
    }

    @Override
    public IPage<QualityRulePO> queryRulePage(Page<QualityRulePO> page, long projectCode, String keywordLike,
                                              Long keywordId, String tableKeywordLike, String templateCode,
                                              String ruleScope, String severity, String qualityDimension,
                                              Boolean enabled, Integer datasourceId, String dimensionTableId,
                                              Long monitorId, Boolean linked, Long tagId) {
        return mybatisMapper.queryRulePage(page, projectCode, keywordLike, keywordId, tableKeywordLike,
                templateCode, ruleScope, severity, qualityDimension, enabled, datasourceId,
                dimensionTableId, monitorId, linked, tagId);
    }

    @Override
    public QualityRulePO queryByIdAndProjectCode(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityRulePO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public List<QualityRulePO> queryByIdsAndProjectCode(Collection<Long> ids, long projectCode) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return mybatisMapper.selectList(new QueryWrapper<QualityRulePO>()
                .eq("project_code", projectCode).in("id", ids));
    }

    @Override
    public List<QualityRulePO> queryByDimensionTableId(long projectCode, String dimensionTableId) {
        return mybatisMapper.selectList(new QueryWrapper<QualityRulePO>()
                .eq("project_code", projectCode)
                .eq("dimension_table_id", dimensionTableId)
                .orderByDesc("update_time", "id"));
    }

    @Override
    public List<QualityRulePO> queryByMonitorId(long projectCode, long monitorId) {
        List<QualityMonitorRulePO> relations = monitorRuleMapper.selectList(new QueryWrapper<QualityMonitorRulePO>()
                .eq("project_code", projectCode).eq("monitor_id", monitorId).orderByAsc("id"));
        if (CollectionUtils.isEmpty(relations)) {
            return Collections.emptyList();
        }
        List<Long> ruleIds = new ArrayList<>(relations.size());
        for (QualityMonitorRulePO relation : relations) {
            ruleIds.add(relation.getRuleId());
        }
        List<QualityRulePO> rules = queryByIdsAndProjectCode(ruleIds, projectCode);
        Map<Long, QualityRulePO> rulesById = new HashMap<>(rules.size());
        for (QualityRulePO rule : rules) {
            rulesById.put(rule.getId(), rule);
        }
        List<QualityRulePO> ordered = new ArrayList<>(rules.size());
        for (Long ruleId : ruleIds) {
            QualityRulePO rule = rulesById.get(ruleId);
            if (rule != null) {
                ordered.add(rule);
            }
        }
        return ordered;
    }

    @Override
    public boolean existsRuleName(long projectCode, String dimensionTableId, String ruleName, Long excludeId) {
        QueryWrapper<QualityRulePO> wrapper = new QueryWrapper<QualityRulePO>()
                .eq("project_code", projectCode)
                .eq("dimension_table_id", dimensionTableId)
                .eq("rule_name", ruleName);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return mybatisMapper.selectCount(wrapper) > 0;
    }

    @Override
    public Map<String, Long> countByTemplateCode(long projectCode) {
        QueryWrapper<QualityRulePO> query = new QueryWrapper<>();
        query.select("template_code", "COUNT(*) AS rule_count")
                .eq("project_code", projectCode)
                .groupBy("template_code");
        Map<String, Long> counts = new HashMap<>();
        for (Map<String, Object> row : mybatisMapper.selectMaps(query)) {
            Map<String, Object> columns = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            columns.putAll(row);
            counts.put((String) columns.get("template_code"), ((Number) columns.get("rule_count")).longValue());
        }
        return counts;
    }

    @Override
    public long countByProjectCode(long projectCode) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityRulePO>().eq("project_code", projectCode));
    }

    @Override
    public long countByProjectCodeAndEnabled(long projectCode, boolean enabled) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityRulePO>()
                .eq("project_code", projectCode).eq("enabled", enabled));
    }

}
