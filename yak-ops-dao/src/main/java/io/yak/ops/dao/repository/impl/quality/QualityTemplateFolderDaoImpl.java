package io.yak.ops.dao.repository.impl.quality;

import io.yak.ops.dao.entity.QualityTemplateFolderPO;
import io.yak.ops.dao.mapper.QualityTemplateFolderMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.quality.QualityTemplateFolderDao;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class QualityTemplateFolderDaoImpl extends BaseDao<QualityTemplateFolderPO, QualityTemplateFolderMapper>
        implements
            QualityTemplateFolderDao {

    public QualityTemplateFolderDaoImpl(@NonNull QualityTemplateFolderMapper mapper) {
        super(mapper);
    }

    @Override
    public QualityTemplateFolderPO queryByIdAndProjectCode(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<QualityTemplateFolderPO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public QualityTemplateFolderPO queryByName(long projectCode, long parentId, String folderName, Long excludeId) {
        QueryWrapper<QualityTemplateFolderPO> wrapper = new QueryWrapper<>();
        wrapper.eq("project_code", projectCode)
                .eq("parent_id", parentId)
                .eq("folder_name", folderName);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return mybatisMapper.selectOne(wrapper.last("LIMIT 1"));
    }

    @Override
    public List<QualityTemplateFolderPO> queryByProject(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<QualityTemplateFolderPO>()
                .eq("project_code", projectCode)
                .orderByAsc("sort_order", "id"));
    }

    @Override
    public long countByParentId(long projectCode, long parentId) {
        return mybatisMapper.selectCount(new QueryWrapper<QualityTemplateFolderPO>()
                .eq("project_code", projectCode).eq("parent_id", parentId));
    }
}
