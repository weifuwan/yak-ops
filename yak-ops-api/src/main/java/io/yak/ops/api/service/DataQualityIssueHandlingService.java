package io.yak.ops.api.service;

import io.yak.ops.api.dto.dataquality.DataQualityIssueHandlingRequest;
import io.yak.ops.api.vo.DataQualityIssueHandlingVO;
import io.yak.ops.api.vo.DataQualityRuleExecutionVO;
import io.yak.ops.dao.entity.User;

import java.util.List;

public interface DataQualityIssueHandlingService {

    DataQualityRuleExecutionVO handleIssue(User user, long projectCode, long ruleExecutionId,
                                           DataQualityIssueHandlingRequest request);

    List<DataQualityIssueHandlingVO> listHandling(User user, long projectCode, long ruleExecutionId);
}
