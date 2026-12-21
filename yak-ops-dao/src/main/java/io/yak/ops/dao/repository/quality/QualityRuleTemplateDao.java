package io.yak.ops.dao.repository.quality;

import io.yak.ops.dao.entity.QualityRuleTemplatePO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface QualityRuleTemplateDao extends IDao<QualityRuleTemplatePO> {

    IPage<QualityRuleTemplatePO> queryPage(Page<QualityRuleTemplatePO> page, long projectCode,
                                           Long folderId, String keyword, Boolean enabled);

    List<QualityRuleTemplatePO> queryList(long projectCode, Long folderId, String keyword, Boolean enabled);

    List<QualityRuleTemplatePO> queryUnfiledList(long projectCode, String keyword, Boolean enabled);

    QualityRuleTemplatePO queryByIdAndProjectCode(long id, long projectCode);

    QualityRuleTemplatePO queryByCode(long projectCode, String templateCode);

    List<QualityRuleTemplatePO> queryByProject(long projectCode);

    long countByFolderId(long projectCode, long folderId);
}
