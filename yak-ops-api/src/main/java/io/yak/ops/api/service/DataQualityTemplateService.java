package io.yak.ops.api.service;

import io.yak.ops.api.dto.dataquality.DataQualityRuleTemplateRequest;
import io.yak.ops.api.dto.dataquality.DataQualityTemplateFolderRequest;
import io.yak.ops.api.vo.DataQualityRuleTemplateVO;
import io.yak.ops.api.vo.DataQualityTemplateFolderVO;
import io.yak.ops.dao.entity.User;

import java.util.List;

public interface DataQualityTemplateService {

    List<DataQualityRuleTemplateVO> listTemplates(User user, long projectCode, Long folderId,
                                                  String keyword, Boolean enabled, Boolean unfiled);

    DataQualityRuleTemplateVO createTemplate(User user, long projectCode,
                                             DataQualityRuleTemplateRequest request);

    DataQualityRuleTemplateVO updateTemplate(User user, long projectCode, long templateId,
                                             DataQualityRuleTemplateRequest request);

    void deleteTemplate(User user, long projectCode, long templateId);

    List<DataQualityTemplateFolderVO> listFolders(User user, long projectCode);

    DataQualityTemplateFolderVO createFolder(User user, long projectCode,
                                             DataQualityTemplateFolderRequest request);

    DataQualityTemplateFolderVO updateFolder(User user, long projectCode, long folderId,
                                             DataQualityTemplateFolderRequest request);

    void deleteFolder(User user, long projectCode, long folderId);
}
