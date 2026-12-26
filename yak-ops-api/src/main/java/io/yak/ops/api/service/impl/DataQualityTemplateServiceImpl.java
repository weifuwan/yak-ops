package io.yak.ops.api.service.impl;

import io.yak.ops.api.service.DataQualityTemplateService;
import io.yak.ops.api.service.ProjectService;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.dao.entity.User;
import io.yak.ops.dao.repository.quality.QualityRuleDao;
import io.yak.ops.plugin.task.dataquality.DataQualityTemplateCatalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DataQualityTemplateServiceImpl implements DataQualityTemplateService {

    private final ProjectService projectService;
    private final DataQualityRuleSupport ruleSupport;
    private final QualityRuleDao qualityRuleDao;

    @Override
    public List<DataQualityRuleTemplateVO> listTemplates(User user, long projectCode) {
        projectService.checkProjectAndAuthThrowException(user, projectCode, null);
        Map<String, Long> counts = qualityRuleDao.countByTemplateCode(projectCode);
        List<DataQualityRuleTemplateVO> result = new ArrayList<>();
        for (DataQualityTemplateCatalog.Template template : DataQualityTemplateCatalog.list()) {
            DataQualityRuleTemplateVO vo = ruleSupport.toTemplateVO(template);
            vo.setRuleCount(counts.getOrDefault(template.getCode(), 0L));
            result.add(vo);
        }
        return result;
    }
}
