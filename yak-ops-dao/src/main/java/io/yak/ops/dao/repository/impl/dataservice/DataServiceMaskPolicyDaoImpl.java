package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceMaskPolicyPO;
import io.yak.ops.dao.mapper.DataServiceMaskPolicyMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceMaskPolicyDao;

import org.springframework.stereotype.Repository;

import java.util.List;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class DataServiceMaskPolicyDaoImpl extends BaseDao<DataServiceMaskPolicyPO, DataServiceMaskPolicyMapper>
        implements DataServiceMaskPolicyDao {

    public DataServiceMaskPolicyDaoImpl(@NonNull DataServiceMaskPolicyMapper mapper) {
        super(mapper);
    }

    @Override
    public List<DataServiceMaskPolicyPO> queryByProject(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceMaskPolicyPO>()
                .eq("project_code", projectCode)
                .orderByDesc("builtin")
                .orderByAsc("id"));
    }

    @Override
    public DataServiceMaskPolicyPO queryByIdAndProject(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceMaskPolicyPO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public boolean existsByProjectAndName(long projectCode, String name, Long excludeId) {
        QueryWrapper<DataServiceMaskPolicyPO> wrapper = new QueryWrapper<DataServiceMaskPolicyPO>()
                .eq("project_code", projectCode)
                .eq("name", name);
        if (excludeId != null) {
            wrapper.ne("id", excludeId);
        }
        return mybatisMapper.selectCount(wrapper) > 0;
    }
}
