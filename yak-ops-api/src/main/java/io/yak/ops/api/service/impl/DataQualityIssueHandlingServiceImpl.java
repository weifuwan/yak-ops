package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.dataquality.DataQualityIssueHandlingRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.DataQualityIssueHandlingService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityIssueHandlingVO;
import io.yak.ops.api.vo.DataQualityRuleExecutionVO;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.dao.entity.QualityIssueHandlingPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityIssueHandlingDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityIssueHandlingServiceImpl implements DataQualityIssueHandlingService {

    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MAX_TYPE_LENGTH = 30;
    private static final String DEFAULT_HANDLING_TYPE = "COMMENT";

    private final ProjectService projectService;
    private final QualityRuleExecutionDao qualityRuleExecutionDao;
    private final QualityIssueHandlingDao qualityIssueHandlingDao;
    private final DataQualityRuleSupport ruleSupport;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DataQualityRuleExecutionVO handleIssue(User user, long projectCode, long ruleExecutionId,
                                                  DataQualityIssueHandlingRequest request) {
        projectService.checkHasProjectWritePermissionThrowException(user, projectCode);
        QualityRuleExecutionPO row = requireRuleExecution(projectCode, ruleExecutionId);
        if (row.getCheckResult() == null || !row.getCheckResult().isProblem()) {
            throw badRequest("只有存在质量问题的规则结果可以填写处理意见");
        }
        if (request == null) {
            throw badRequest("处理内容不能为空");
        }
        String content = StringUtils.trimToNull(request.getContent());
        if (content == null || content.length() > MAX_CONTENT_LENGTH) {
            throw badRequest("处理内容不能为空且不能超过 " + MAX_CONTENT_LENGTH + " 个字符");
        }
        String handlingType = StringUtils.defaultIfBlank(
                StringUtils.trimToNull(request.getHandlingType()), DEFAULT_HANDLING_TYPE).toUpperCase(Locale.ROOT);
        if (handlingType.length() > MAX_TYPE_LENGTH) {
            throw badRequest("处理类型不能超过 " + MAX_TYPE_LENGTH + " 个字符");
        }
        String feedbackType = StringUtils.trimToNull(request.getFeedbackType());
        if (feedbackType != null && feedbackType.length() > MAX_TYPE_LENGTH) {
            throw badRequest("反馈类型不能超过 " + MAX_TYPE_LENGTH + " 个字符");
        }
        Date now = new Date();
        QualityIssueHandlingPO handling = new QualityIssueHandlingPO();
        handling.setProjectCode(projectCode);
        handling.setExecutionId(row.getExecutionId());
        handling.setRuleExecutionId(row.getId());
        handling.setRuleId(row.getRuleId());
        handling.setHandlingType(handlingType);
        handling.setFeedbackType(feedbackType);
        handling.setContent(content);
        handling.setHandlerName(actor(user));
        handling.setHandleTime(now);
        handling.setCreateTime(now);
        qualityIssueHandlingDao.insert(handling);

        row.setHandleStatus(DataQualityHandleStatus.HANDLED);
        row.setUpdateTime(now);
        if (!qualityRuleExecutionDao.updateById(row)) {
            throw new ServiceException(Status.INTERNAL_SERVER_ERROR_ARGS);
        }
        List<QualityIssueHandlingPO> records = qualityIssueHandlingDao
                .queryByRuleExecutionId(projectCode, row.getId());
        return toRuleExecutionVO(row, records);
    }

    @Override
    public List<DataQualityIssueHandlingVO> listHandling(User user, long projectCode, long ruleExecutionId) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        QualityRuleExecutionPO row = requireRuleExecution(projectCode, ruleExecutionId);
        List<DataQualityIssueHandlingVO> result = new ArrayList<>();
        for (QualityIssueHandlingPO handling : qualityIssueHandlingDao
                .queryByRuleExecutionId(projectCode, row.getId())) {
            result.add(ruleSupport.toHandlingVO(handling));
        }
        return result;
    }

    private QualityRuleExecutionPO requireRuleExecution(long projectCode, long ruleExecutionId) {
        QualityRuleExecutionPO row = qualityRuleExecutionDao.queryById(ruleExecutionId);
        if (row == null || row.getProjectCode() == null || row.getProjectCode() != projectCode) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        return row;
    }

    private DataQualityRuleExecutionVO toRuleExecutionVO(QualityRuleExecutionPO row,
                                                         List<QualityIssueHandlingPO> records) {
        DataQualityRuleExecutionVO vo = ruleSupport.toRuleExecutionVO(row);
        List<DataQualityIssueHandlingVO> handlingVOs = new ArrayList<>();
        for (QualityIssueHandlingPO record : records) {
            handlingVOs.add(ruleSupport.toHandlingVO(record));
        }
        vo.setHandlingRecords(handlingVOs);
        vo.setHandlingCount(handlingVOs.size());
        return vo;
    }

    private static String actor(User user) {
        if (user == null) {
            return "system";
        }
        return StringUtils.defaultIfBlank(user.getUserName(), String.valueOf(user.getId()));
    }

    private static ServiceException badRequest(String message) {
        return new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, message);
    }
}
