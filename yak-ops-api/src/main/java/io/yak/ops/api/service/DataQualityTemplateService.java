package io.yak.ops.api.service;

import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.dao.entity.User;

import java.util.List;

public interface DataQualityTemplateService {

    List<DataQualityRuleTemplateVO> listTemplates(User user, long projectCode);
}
