package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityRuleTemplatePO;
import io.yak.ops.dao.mapper.QualityRuleTemplateMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityRuleTemplateDao;

import org.apache.commons.lang3.StringUtils;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class QualityRuleTemplateDaoImpl extends BaseDao<QualityRuleTemplatePO, QualityRuleTemplateMapper>
        implements
            QualityRuleTemplateDao {

    public QualityRuleTemplateDaoImpl(@NonNull QualityRuleTemplateMapper mapper) {
        super(mapper);
    }

    @Override
    public IPage<QualityRuleTemplatePO> queryPage(Page<QualityRuleTemplatePO> page, long projectCode,
                                                  Long folderId, String keyword, Boolean enabled) {
        return mybatisMapper.selectPage(page, buildQuery(projectCode, folderId, keyword, enabled));
    }

    @Override
    public List<QualityRuleTemplatePO> queryList(long projectCode, Long folderId, String keyword,
                                                 Boolean enabled) {
        return mybatisMapper.selectList(buildQuery(projectCode, folderId, keyword, enabled));
    }

    @Override
    public List<QualityRuleTemplatePO> queryUnfiledList(long projectCode, String keyword,
                                                        Boolean enabled) {
        QueryWrapper<QualityRuleTemplatePO> wrapper = buildQuery(projectCode, null, keyword, enabled);
        wrapper.isNull("folder_id");
        return mybatisMapper.selectList(wrapper);
    }

    private QueryWrapper<QualityRuleTemplatePO> buildQuery(long projectCode, Long folderId,
                                                           String keyword, Boolean enabled) {
        QueryWrapper<QualityRuleTemplatePO> wrapper = new QueryWrapper<>();
        wrapper.eq("project_code", projectCode);
        if (folderId != null) {
            wrapper.eq("folder_id", folderId);
        }
        if (StringUtils.isNotBlank(keyword)) {
            String escaped = keyword.trim().toLowerCase();
            wrapper.and(query -> query
                    .apply("LOWER(template_name) LIKE {0}", "%" + escaped + "%")
                    .or()
                    .apply("LOWER(template_code) LIKE {0}", "%" + escaped + "%"));
        }
        if (enabled != null) {
            wrapper.eq("enabled", enabled);
        }
        wrapper.orderByAsc("sort_order", "id");
        return wrapper;
    }

    @Override
    public QualityRuleTemplatePO queryByIdAndProjectCode(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityRuleTemplatePO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public QualityRuleTemplatePO queryByCode(long projectCode, String templateCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityRuleTemplatePO>()
                .eq("project_code", projectCode).eq("template_code", templateCode));
    }

    @Override
    public List<QualityRuleTemplatePO> queryByProject(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<QualityRuleTemplatePO>()
                .eq("project_code", projectCode)
                .orderByAsc("sort_order", "id"));
    }

    @Override
    public long countByFolderId(long projectCode, long folderId) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityRuleTemplatePO>()
                .eq("project_code", projectCode).eq("folder_id", folderId));
    }
}
