package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceApiVersionPO;
import io.yak.ops.dao.mapper.DataServiceApiVersionMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceApiVersionDao;

import org.springframework.stereotype.Repository;

import java.util.List;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;

import lombok.NonNull;

@Repository
public class DataServiceApiVersionDaoImpl extends BaseDao<DataServiceApiVersionPO, DataServiceApiVersionMapper>
        implements DataServiceApiVersionDao {

    public DataServiceApiVersionDaoImpl(@NonNull DataServiceApiVersionMapper mapper) {
        super(mapper);
    }

    @Override
    public List<DataServiceApiVersionPO> queryByApiId(long apiId) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceApiVersionPO>()
                .eq("api_id", apiId).orderByDesc("version_no", "id"));
    }

    @Override
    public List<DataServiceApiVersionPO> queryByProject(long projectCode) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceApiVersionPO>()
                .eq("project_code", projectCode).orderByDesc("id"));
    }

    @Override
    public DataServiceApiVersionPO queryByIdAndApi(long id, long apiId) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceApiVersionPO>()
                .eq("id", id).eq("api_id", apiId));
    }

    @Override
    public DataServiceApiVersionPO queryLatest(long apiId) {
        List<DataServiceApiVersionPO> rows = mybatisMapper.selectList(new QueryWrapper<DataServiceApiVersionPO>()
                .eq("api_id", apiId).orderByDesc("version_no").last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public DataServiceApiVersionPO queryPublishedByPath(String path) {
        List<DataServiceApiVersionPO> rows = mybatisMapper.selectList(new QueryWrapper<DataServiceApiVersionPO>()
                .eq("path", path).eq("status", DataServiceApiVersionPO.STATUS_PUBLISHED)
                .orderByDesc("id").last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public long countPublishedPathExcludingApi(String path, long excludeApiId) {
        return mybatisMapper.selectCount(new QueryWrapper<DataServiceApiVersionPO>()
                .eq("path", path).eq("status", DataServiceApiVersionPO.STATUS_PUBLISHED)
                .ne("api_id", excludeApiId));
    }

    @Override
    public int archiveActiveByApi(long apiId) {
        return mybatisMapper.update(null, new UpdateWrapper<DataServiceApiVersionPO>()
                .eq("api_id", apiId)
                .ne("status", DataServiceApiVersionPO.STATUS_ARCHIVED)
                .set("status", DataServiceApiVersionPO.STATUS_ARCHIVED));
    }

    @Override
    public int deleteByApiId(long apiId) {
        return mybatisMapper.delete(new QueryWrapper<DataServiceApiVersionPO>().eq("api_id", apiId));
    }
}
