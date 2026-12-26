package io.yak.ops.api.service.impl;

import io.yak.ops.api.service.DataQualityTemplateService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.plugin.task.dataquality.DataQualityTemplateCatalog;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityTemplateServiceImpl implements DataQualityTemplateService {

    private final ProjectService projectService;
    private final DataQualityRuleSupport ruleSupport;

    @Override
    public List<DataQualityRuleTemplateVO> listTemplates(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        List<DataQualityRuleTemplateVO> result = new ArrayList<>();
        for (DataQualityTemplateCatalog.Template template : DataQualityTemplateCatalog.list()) {
            result.add(ruleSupport.toTemplateVO(template));
        }
        return result;
    }
}
