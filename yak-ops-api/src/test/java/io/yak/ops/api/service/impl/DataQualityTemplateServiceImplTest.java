package io.yak.ops.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.plugin.task.dataquality.DataQualityTemplateCatalog;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DataQualityTemplateServiceImplTest {

    @Mock
    private ProjectService projectService;
    @Mock
    private QualityRuleDao qualityRuleDao;

    @Test
    void countsProjectRulesAndKeepsUnusedTemplates() {
        DataQualityTemplateServiceImpl service = new DataQualityTemplateServiceImpl(
                projectService, new DataQualityRuleSupport(), qualityRuleDao);
        when(qualityRuleDao.countByTemplateCode(1001L)).thenReturn(Collections.singletonMap("CUSTOM_SQL", 3L));

        List<DataQualityRuleTemplateVO> templates = service.listTemplates(new User(), 1001L);

        assertEquals(DataQualityTemplateCatalog.list().size(), templates.size());
        for (DataQualityRuleTemplateVO template : templates) {
            assertEquals("CUSTOM_SQL".equals(template.getCode()) ? 3L : 0L, template.getRuleCount());
        }
    }

    @Test
    void deniesAccessBeforeQueryingProjectCounts() {
        DataQualityTemplateServiceImpl service = new DataQualityTemplateServiceImpl(
                projectService, new DataQualityRuleSupport(), qualityRuleDao);
        User user = new User();
        doThrow(new ServiceException("denied")).when(projectService)
                .checkProjectAndAuthThrowException(user, 1001L, null);

        assertThrows(ServiceException.class, () -> service.listTemplates(user, 1001L));
        verifyNoInteractions(qualityRuleDao);
    }
}
