package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.yak.ops.api.dto.dataquality.DataQualityRuleTemplateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTemplateFolderRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.common.enums.DataQualityComparisonOperator;
import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.dao.entity.QualityRuleTemplatePO;
import io.yak.ops.dao.entity.QualityTemplateFolderPO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityRuleTemplateDao;
import io.yak.ops.dao.repository.quality.QualityTemplateFolderDao;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataQualityTemplateServiceImplTest {

    private static final long PROJECT_CODE = 1001L;

    @Mock
    private ProjectService projectService;
    @Mock
    private QualityRuleTemplateDao qualityRuleTemplateDao;
    @Mock
    private QualityTemplateFolderDao qualityTemplateFolderDao;

    @InjectMocks
    private DataQualityTemplateServiceImpl service;

    @Test
    void listReturnsBuiltinsAndFiltersByFolderKeywordAndEnabled() {
        QualityRuleTemplatePO custom = new QualityRuleTemplatePO();
        custom.setId(8L);
        custom.setProjectCode(PROJECT_CODE);
        custom.setTemplateCode("ORDER_RANGE");
        custom.setTemplateName("订单金额范围");
        custom.setRuleType(DataQualityRuleType.COLUMN_RANGE);
        custom.setRuleScope(DataQualityRuleType.COLUMN_RANGE.getScope());
        custom.setQualityDimension("有效性");
        custom.setEnabled(true);
        custom.setBuiltin(false);
        custom.setParameterSchemaJson("{\"comparisonOperator\":\"EQ\",\"threshold\":0,\"thresholdEnd\":100}");
        when(qualityTemplateFolderDao.queryByProject(PROJECT_CODE)).thenReturn(Collections.emptyList());
        when(qualityRuleTemplateDao.queryList(PROJECT_CODE, null, "订单", true))
                .thenReturn(Collections.singletonList(custom));

        java.util.List<DataQualityRuleTemplateVO> templates =
                service.listTemplates(user(), PROJECT_CODE, null, "订单", true, false);

        assertEquals(1, templates.size());
        assertEquals("ORDER_RANGE", templates.get(0).getTemplateCode());
        assertEquals(new BigDecimal("100"), templates.get(0).getThresholdEnd());
        assertEquals(6, service.listTemplates(user(), PROJECT_CODE, null, null, true, false).size());
    }

    @Test
    void createRejectsBuiltinTemplateCode() {
        DataQualityRuleTemplateRequest request = validTemplateRequest();
        request.setTemplateCode("TABLE_ROW_COUNT");

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.createTemplate(user(), PROJECT_CODE, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
        verify(qualityRuleTemplateDao, never()).insert(any(QualityRuleTemplatePO.class));
    }

    @Test
    void createStoresDefaultsAndReturnsParameterValues() {
        when(qualityRuleTemplateDao.queryByProject(PROJECT_CODE)).thenReturn(Collections.emptyList());
        AtomicReference<QualityRuleTemplatePO> stored = new AtomicReference<>();
        doAnswer(invocation -> {
            QualityRuleTemplatePO template = invocation.getArgument(0);
            template.setId(7L);
            stored.set(template);
            return 1;
        }).when(qualityRuleTemplateDao).insert(any(QualityRuleTemplatePO.class));
        DataQualityRuleTemplateRequest request = validTemplateRequest();

        DataQualityRuleTemplateVO result = service.createTemplate(user(), PROJECT_CODE, request);

        assertNotNull(result.getId());
        assertEquals("ORDER_NON_NULL", result.getTemplateCode());
        assertEquals(DataQualityComparisonOperator.GTE, result.getComparisonOperator());
        assertEquals(new BigDecimal("100"), result.getThreshold());
        assertEquals(DataQualityRuleType.COLUMN_NOT_NULL, stored.get().getRuleType());
        assertTrue(stored.get().getParameterSchemaJson().contains("\"GTE\""));
        assertTrue(stored.get().getParameterSchemaJson().contains("100"));
        assertEquals(Boolean.FALSE, result.getBuiltin());
    }

    @Test
    void updateFolderRejectsCycle() {
        QualityTemplateFolderPO folder = folder(5L, 0L, "A");
        QualityTemplateFolderPO child = folder(6L, 5L, "B");
        when(qualityTemplateFolderDao.queryByIdAndProjectCode(5L, PROJECT_CODE)).thenReturn(folder);
        when(qualityTemplateFolderDao.queryByIdAndProjectCode(6L, PROJECT_CODE)).thenReturn(child);
        DataQualityTemplateFolderRequest request = new DataQualityTemplateFolderRequest();
        request.setFolderName("A");
        request.setParentId(6L);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.updateFolder(user(), PROJECT_CODE, 5L, request));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
        verify(qualityTemplateFolderDao, never()).updateById(any(QualityTemplateFolderPO.class));
    }

    @Test
    void deleteFolderRejectsNonEmptyFolder() {
        when(qualityTemplateFolderDao.queryByIdAndProjectCode(5L, PROJECT_CODE))
                .thenReturn(folder(5L, 0L, "A"));
        when(qualityTemplateFolderDao.countByParentId(PROJECT_CODE, 5L)).thenReturn(1L);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.deleteFolder(user(), PROJECT_CODE, 5L));

        assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
        verify(qualityTemplateFolderDao, never()).deleteById(any());
    }

    private static User user() {
        User user = new User();
        user.setId(1);
        user.setUserName("tester");
        return user;
    }

    private static DataQualityRuleTemplateRequest validTemplateRequest() {
        DataQualityRuleTemplateRequest request = new DataQualityRuleTemplateRequest();
        request.setTemplateCode("ORDER_NON_NULL");
        request.setTemplateName("订单ID非空率");
        request.setDescription("检查订单ID非空率");
        request.setRuleType(DataQualityRuleType.COLUMN_NOT_NULL);
        request.setComparisonOperator(DataQualityComparisonOperator.GTE);
        request.setThreshold(new BigDecimal("100"));
        request.setEnumValues(Arrays.asList("ignored"));
        return request;
    }

    private static QualityTemplateFolderPO folder(long id, long parentId, String name) {
        QualityTemplateFolderPO folder = new QualityTemplateFolderPO();
        folder.setId(id);
        folder.setProjectCode(PROJECT_CODE);
        folder.setParentId(parentId);
        folder.setFolderName(name);
        return folder;
    }
}
