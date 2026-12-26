package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.api.dto.dataquality.DataQualityIssueHandlingRequest;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityIssueHandlingVO;
import io.yak.ops.api.vo.DataQualityRuleExecutionVO;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.common.enums.DataQualityHandleStatus;
import io.yak.ops.dao.entity.QualityIssueHandlingPO;
import io.yak.ops.dao.entity.QualityRuleExecutionPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityIssueHandlingDao;
import io.yak.ops.dao.repository.quality.QualityRuleExecutionDao;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataQualityIssueHandlingServiceImplTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private QualityRuleExecutionDao qualityRuleExecutionDao;
    @Mock
    private QualityIssueHandlingDao qualityIssueHandlingDao;
    @Spy
    private DataQualityRuleSupport ruleSupport = new DataQualityRuleSupport();

    @InjectMocks
    private DataQualityIssueHandlingServiceImpl service;

    @Test
    void handleIssuePersistsRecordAndMarksRuleExecutionHandled() {
        User user = user();
        when(qualityRuleExecutionDao.queryById(15L)).thenReturn(ruleExecution(1001L,
                DataQualityCheckResult.RED));
        when(qualityIssueHandlingDao.insert(any(QualityIssueHandlingPO.class))).thenAnswer(invocation -> {
            QualityIssueHandlingPO row = invocation.getArgument(0);
            row.setId(3L);
            return 1;
        });
        when(qualityIssueHandlingDao.queryByRuleExecutionId(1001L, 15L))
                .thenReturn(Collections.singletonList(handling(3L)));
        when(qualityRuleExecutionDao.updateById(any(QualityRuleExecutionPO.class))).thenReturn(true);

        DataQualityIssueHandlingRequest request = new DataQualityIssueHandlingRequest();
        request.setContent(" 已确认并修复 ");
        DataQualityRuleExecutionVO result = service.handleIssue(user, 1001L, 15L, request);

        assertEquals(DataQualityHandleStatus.HANDLED, result.getHandleStatus());
        assertEquals(Integer.valueOf(1), result.getHandlingCount());
        assertEquals(1, result.getHandlingRecords().size());
        ArgumentCaptor<QualityIssueHandlingPO> captor = ArgumentCaptor.forClass(QualityIssueHandlingPO.class);
        verify(qualityIssueHandlingDao).insert(captor.capture());
        QualityIssueHandlingPO inserted = captor.getValue();
        assertEquals(1001L, inserted.getProjectCode().longValue());
        assertEquals(5L, inserted.getExecutionId().longValue());
        assertEquals(15L, inserted.getRuleExecutionId().longValue());
        assertEquals("COMMENT", inserted.getHandlingType());
        assertEquals("已确认并修复", inserted.getContent());
        assertEquals("tester", inserted.getHandlerName());
        verify(qualityRuleExecutionDao).updateById(any(QualityRuleExecutionPO.class));
    }

    @Test
    void rejectsNonProblemAndCrossProjectHandling() {
        User user = user();
        DataQualityIssueHandlingRequest request = new DataQualityIssueHandlingRequest();
        request.setContent("处理");
        when(qualityRuleExecutionDao.queryById(15L))
                .thenReturn(ruleExecution(1001L, DataQualityCheckResult.PASSED));
        assertThrows(ServiceException.class, () -> service.handleIssue(user, 1001L, 15L, request));

        when(qualityRuleExecutionDao.queryById(16L))
                .thenReturn(ruleExecution(1002L, DataQualityCheckResult.RED));
        assertThrows(ServiceException.class, () -> service.handleIssue(user, 1001L, 16L, request));

        when(qualityRuleExecutionDao.queryById(17L))
                .thenReturn(ruleExecution(1001L, DataQualityCheckResult.RED));
        DataQualityIssueHandlingRequest empty = new DataQualityIssueHandlingRequest();
        empty.setContent("  ");
        assertThrows(ServiceException.class, () -> service.handleIssue(user, 1001L, 17L, empty));
    }

    @Test
    void listsHandlingRecordsInProjectScope() {
        when(qualityRuleExecutionDao.queryById(15L))
                .thenReturn(ruleExecution(1001L, DataQualityCheckResult.RED));
        when(qualityIssueHandlingDao.queryByRuleExecutionId(1001L, 15L))
                .thenReturn(Collections.singletonList(handling(3L)));

        List<DataQualityIssueHandlingVO> records = service.listHandling(user(), 1001L, 15L);

        assertEquals(1, records.size());
        assertEquals("已确认并修复", records.get(0).getContent());
        assertEquals("tester", records.get(0).getHandlerName());
        verify(projectService).checkProjectAndAuthThrowException(any(User.class), eq(1001L), eq(null));
    }

    private static User user() {
        User user = new User();
        user.setId(7);
        user.setUserName("tester");
        return user;
    }

    private static QualityRuleExecutionPO ruleExecution(long projectCode, DataQualityCheckResult result) {
        QualityRuleExecutionPO row = new QualityRuleExecutionPO();
        row.setId(15L);
        row.setProjectCode(projectCode);
        row.setExecutionId(5L);
        row.setRuleId(101L);
        row.setRuleName("行数规则");
        row.setCheckResult(result);
        row.setHandleStatus(DataQualityHandleStatus.UNHANDLED);
        return row;
    }

    private static QualityIssueHandlingPO handling(long id) {
        QualityIssueHandlingPO row = new QualityIssueHandlingPO();
        row.setId(id);
        row.setProjectCode(1001L);
        row.setExecutionId(5L);
        row.setRuleExecutionId(15L);
        row.setRuleId(101L);
        row.setHandlingType("COMMENT");
        row.setContent("已确认并修复");
        row.setHandlerName("tester");
        row.setHandleTime(new java.util.Date());
        return row;
    }
}
