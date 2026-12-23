package io.yak.ops.dao.mapper;

import io.yak.ops.dao.entity.QualityRulePO;

import org.apache.ibatis.annotations.Param;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;

public interface QualityRuleMapper extends BaseMapper<QualityRulePO> {

    @InterceptorIgnore(tenantLine = "1")
    IPage<QualityRulePO> queryRulePage(IPage<QualityRulePO> page,
                                       @Param("projectCode") long projectCode,
                                       @Param("keywordLike") String keywordLike,
                                       @Param("keywordId") Long keywordId,
                                       @Param("tableKeywordLike") String tableKeywordLike,
                                       @Param("templateCode") String templateCode,
                                       @Param("ruleScope") String ruleScope,
                                       @Param("severity") String severity,
                                       @Param("qualityDimension") String qualityDimension,
                                       @Param("enabled") Boolean enabled,
                                       @Param("datasourceId") Integer datasourceId,
                                       @Param("dimensionTableId") String dimensionTableId,
                                       @Param("monitorId") Long monitorId,
                                       @Param("linked") Boolean linked,
                                       @Param("tagId") Long tagId);
}
