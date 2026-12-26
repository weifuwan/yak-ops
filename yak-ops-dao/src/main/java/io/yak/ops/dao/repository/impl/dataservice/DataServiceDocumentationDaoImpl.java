package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceDocumentationPO;
import io.yak.ops.dao.mapper.DataServiceDocumentationMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceDocumentationDao;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

import lombok.NonNull;

@Repository
public class DataServiceDocumentationDaoImpl
        extends BaseDao<DataServiceDocumentationPO, DataServiceDocumentationMapper>
        implements DataServiceDocumentationDao {

    public DataServiceDocumentationDaoImpl(@NonNull DataServiceDocumentationMapper mapper) {
        super(mapper);
    }

    @Override
    public DataServiceDocumentationPO queryByApiId(long apiId) {
        return mybatisMapper.selectById(apiId);
    }

    @Override
    public void deleteByApiId(long apiId) {
        mybatisMapper.delete(new QueryWrapper<DataServiceDocumentationPO>().eq("api_id", apiId));
    }
}
