package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceAlertEventPO;
import io.yak.ops.dao.mapper.DataServiceAlertEventMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceAlertEventDao;

import java.util.Date;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class DataServiceAlertEventDaoImpl extends BaseDao<DataServiceAlertEventPO, DataServiceAlertEventMapper>
        implements
            DataServiceAlertEventDao {

    public DataServiceAlertEventDaoImpl(@NonNull DataServiceAlertEventMapper mapper) {
        super(mapper);
    }

    @Override
    public IPage<DataServiceAlertEventPO> queryPage(Page<DataServiceAlertEventPO> page, long projectCode,
                                                    Long apiId, Boolean acknowledged) {
        QueryWrapper<DataServiceAlertEventPO> wrapper = new QueryWrapper<DataServiceAlertEventPO>()
                .eq("project_code", projectCode);
        if (apiId != null) {
            wrapper.eq("api_id", apiId);
        }
        if (acknowledged != null) {
            wrapper.eq("acknowledged", acknowledged);
        }
        return mybatisMapper.selectPage(page, wrapper.orderByDesc("create_time", "id"));
    }

    @Override
    public long countUnread(long projectCode, Long apiId) {
        QueryWrapper<DataServiceAlertEventPO> wrapper = new QueryWrapper<DataServiceAlertEventPO>()
                .eq("project_code", projectCode).eq("acknowledged", false);
        if (apiId != null) {
            wrapper.eq("api_id", apiId);
        }
        return mybatisMapper.selectCount(wrapper);
    }

    @Override
    public DataServiceAlertEventPO queryByIdAndProject(long id, long projectCode) {
        return mybatisMapper.selectOne(new QueryWrapper<DataServiceAlertEventPO>()
                .eq("id", id).eq("project_code", projectCode));
    }

    @Override
    public int acknowledge(long id, long projectCode, Date now) {
        return mybatisMapper.update(null, new UpdateWrapper<DataServiceAlertEventPO>()
                .eq("id", id).eq("project_code", projectCode).eq("acknowledged", false)
                .set("acknowledged", true)
                .set("acknowledged_at", now));
    }

    @Override
    public int acknowledgeAll(long projectCode, Long apiId, Date now) {
        UpdateWrapper<DataServiceAlertEventPO> wrapper = new UpdateWrapper<DataServiceAlertEventPO>()
                .eq("project_code", projectCode).eq("acknowledged", false)
                .set("acknowledged", true)
                .set("acknowledged_at", now);
        if (apiId != null) {
            wrapper.eq("api_id", apiId);
        }
        return mybatisMapper.update(null, wrapper);
    }

    @Override
    public int updateWebhookResult(long id, String status, String error) {
        return mybatisMapper.update(null, new UpdateWrapper<DataServiceAlertEventPO>()
                .eq("id", id)
                .set("webhook_status", status)
                .set("webhook_error", error));
    }

    @Override
    public int deleteByApiId(long apiId) {
        return mybatisMapper.delete(new QueryWrapper<DataServiceAlertEventPO>().eq("api_id", apiId));
    }
}
