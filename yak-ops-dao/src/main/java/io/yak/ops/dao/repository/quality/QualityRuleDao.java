package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityRulePO;
import io.yak.ops.dao.repository.IDao;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface QualityRuleDao extends IDao<QualityRulePO> {

    IPage<QualityRulePO> queryRulePage(Page<QualityRulePO> page, long projectCode, String keywordLike,
                                       Long keywordId, String tableKeywordLike, String templateCode,
                                       String ruleScope, String severity, String qualityDimension,
                                       Boolean enabled, Integer datasourceId, String dimensionTableId,
                                       Long monitorId, Boolean linked, Long tagId);

    QualityRulePO queryByIdAndProjectCode(long id, long projectCode);

    List<QualityRulePO> queryByIdsAndProjectCode(Collection<Long> ids, long projectCode);

    List<QualityRulePO> queryByDimensionTableId(long projectCode, String dimensionTableId);

    List<QualityRulePO> queryByMonitorId(long projectCode, long monitorId);

    boolean existsRuleName(long projectCode, String dimensionTableId, String ruleName, Long excludeId);

    Map<String, Long> countByTemplateCode(long projectCode);

    long countByProjectCode(long projectCode);

    long countByProjectCodeAndEnabled(long projectCode, boolean enabled);
}
