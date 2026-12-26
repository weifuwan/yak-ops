package io.yak.ops.api.service;

import io.yak.ops.api.dto.dataquality.DataQualityRuleBatchGenerateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleBatchStatusRequest;
import io.yak.ops.api.dto.dataquality.DataQualityRuleRequest;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityRuleVO;
import io.yak.ops.common.enums.DataQualityQualityDimension;
import io.yak.ops.common.enums.DataQualityRuleScope;
import io.yak.ops.common.enums.DataQualitySeverity;
import io.yak.ops.dao.entity.User;

import java.util.List;
import java.util.Map;

public interface DataQualityRuleService {

    PageInfo<DataQualityRuleVO> listRules(User user, long projectCode, int pageNo, int pageSize,
                                          String keyword, String tableKeyword, String templateCode,
                                          DataQualityRuleScope ruleScope, DataQualitySeverity severity,
                                          DataQualityQualityDimension qualityDimension, Boolean enabled,
                                          Integer datasourceId, String dimensionTableId, Long monitorId,
                                          Boolean linked, Long tagId);

    DataQualityRuleVO getRule(User user, long projectCode, long id);

    DataQualityRuleVO createRule(User user, long projectCode, DataQualityRuleRequest request);

    DataQualityRuleVO updateRule(User user, long projectCode, long id, DataQualityRuleRequest request);

    void deleteRule(User user, long projectCode, long id);

    void updateBatchStatus(User user, long projectCode, DataQualityRuleBatchStatusRequest request);

    Map<String, Object> batchGenerateRules(User user, long projectCode,
                                           DataQualityRuleBatchGenerateRequest request);

    List<DataQualityRuleVO> listRulesByIds(long projectCode, List<Long> ids);
}
