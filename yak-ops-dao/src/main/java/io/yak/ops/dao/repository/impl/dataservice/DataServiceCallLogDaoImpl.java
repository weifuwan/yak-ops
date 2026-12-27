package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceCallLogHourlyPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.mapper.DataServiceCallLogHourlyMapper;
import io.yak.ops.dao.mapper.DataServiceCallLogMapper;
import io.yak.ops.dao.repository.BaseDao;
import io.yak.ops.dao.repository.dataservice.DataServiceCallLogDao;

import org.apache.commons.lang3.StringUtils;

import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.NonNull;

@Repository
public class DataServiceCallLogDaoImpl extends BaseDao<DataServiceCallLogPO, DataServiceCallLogMapper>
        implements
            DataServiceCallLogDao {

    private final DataServiceCallLogHourlyMapper hourlyMapper;

    public DataServiceCallLogDaoImpl(@NonNull DataServiceCallLogMapper mapper,
                                     @NonNull DataServiceCallLogHourlyMapper hourlyMapper) {
        super(mapper);
        this.hourlyMapper = hourlyMapper;
    }

    @Override
    public List<DataServiceCallLogPO> queryRecent(Long projectCode, Long apiId, int limit) {
        QueryWrapper<DataServiceCallLogPO> wrapper = new QueryWrapper<DataServiceCallLogPO>();
        if (projectCode != null) {
            wrapper.eq("project_code", projectCode);
        }
        if (apiId != null) {
            wrapper.eq("api_id", apiId);
        }
        wrapper.orderByDesc("create_time", "id").last("LIMIT " + Math.max(1, limit));
        return mybatisMapper.selectList(wrapper);
    }

    @Override
    public IPage<DataServiceCallLogPO> queryPageByProject(Page<DataServiceCallLogPO> page, long projectCode,
                                                          Long apiId, Long consumerId, String callerType,
                                                          Boolean success, String keyword,
                                                          Long minDurationMs, Date start, Date end) {
        QueryWrapper<DataServiceCallLogPO> wrapper = new QueryWrapper<DataServiceCallLogPO>()
                .eq("project_code", projectCode);
        if (apiId != null) {
            wrapper.eq("api_id", apiId);
        }
        if (consumerId != null) {
            wrapper.eq("consumer_id", consumerId);
        }
        if (StringUtils.isNotBlank(callerType)) {
            wrapper.eq("caller_type", callerType);
        }
        if (success != null) {
            wrapper.eq("success", success);
        }
        if (minDurationMs != null) {
            wrapper.ge("duration_ms", minDurationMs);
        }
        if (start != null) {
            wrapper.ge("create_time", start);
        }
        if (end != null) {
            wrapper.lt("create_time", end);
        }
        if (StringUtils.isNotBlank(keyword)) {
            String value = keyword.trim();
            wrapper.and(w -> w.like("request_id", value)
                    .or().like("service_name", value)
                    .or().like("service_path", value)
                    .or().like("api_key_name", value));
        }
        return mybatisMapper.selectPage(page, wrapper.orderByDesc("create_time", "id"));
    }

    @Override
    public long countByApiSince(long projectCode, long apiId, Date since) {
        return mybatisMapper.selectCount(new QueryWrapper<DataServiceCallLogPO>()
                .eq("project_code", projectCode).eq("api_id", apiId)
                .ge("create_time", since).ne("caller_type", "CONSOLE"));
    }

    @Override
    public long countFailuresByApiSince(long projectCode, long apiId, Date since) {
        return mybatisMapper.selectCount(new QueryWrapper<DataServiceCallLogPO>()
                .eq("project_code", projectCode).eq("api_id", apiId).eq("success", false)
                .ge("create_time", since).ne("caller_type", "CONSOLE"));
    }

    @Override
    public long countServerFailuresByApiSince(long projectCode, long apiId, Date since) {
        return mybatisMapper.selectCount(new QueryWrapper<DataServiceCallLogPO>()
                .eq("project_code", projectCode).eq("api_id", apiId).eq("success", false)
                .ge("create_time", since).ne("caller_type", "CONSOLE")
                .and(w -> w.ge("http_status", 500).or().isNull("http_status")));
    }

    @Override
    public Double averageDurationMsSince(long projectCode, long apiId, Date since) {
        List<Object> values = mybatisMapper.selectObjs(new QueryWrapper<DataServiceCallLogPO>()
                .select("AVG(duration_ms)")
                .eq("project_code", projectCode).eq("api_id", apiId)
                .ge("create_time", since).ne("caller_type", "CONSOLE"));
        if (values == null || values.isEmpty() || !(values.get(0) instanceof Number)) {
            return null;
        }
        return ((Number) values.get(0)).doubleValue();
    }

    @Override
    public List<DataServiceCallLogPO> queryRawBetweenByConsumer(long projectCode, long consumerId,
                                                                Date start, Date end) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceCallLogPO>()
                .eq("project_code", projectCode).eq("consumer_id", consumerId)
                .ge("create_time", start).lt("create_time", end)
                .orderByAsc("create_time", "id"));
    }

    @Override
    public List<DataServiceCallLogPO> queryRawBetween(Long projectCode, Long apiId, Date start, Date end) {
        QueryWrapper<DataServiceCallLogPO> wrapper = new QueryWrapper<DataServiceCallLogPO>()
                .ge("create_time", start).lt("create_time", end);
        if (projectCode != null) {
            wrapper.eq("project_code", projectCode);
        }
        if (apiId != null) {
            wrapper.eq("api_id", apiId);
        }
        return mybatisMapper.selectList(wrapper.orderByAsc("create_time", "id"));
    }

    @Override
    public List<DataServiceCallLogHourlyPO> queryHourlyBetween(Long projectCode, Long apiId, Date start, Date end) {
        QueryWrapper<DataServiceCallLogHourlyPO> wrapper = new QueryWrapper<DataServiceCallLogHourlyPO>()
                .ge("bucket_hour", start).lt("bucket_hour", end);
        if (projectCode != null) {
            wrapper.eq("project_code", projectCode);
        }
        if (apiId != null) {
            wrapper.eq("api_id", apiId);
        }
        return hourlyMapper.selectList(wrapper);
    }

    @Override
    public DataServiceCallLogHourlyPO queryHourly(long projectCode, long apiId, Date bucketHour) {
        return hourlyMapper.selectOne(new QueryWrapper<DataServiceCallLogHourlyPO>()
                .eq("project_code", projectCode).eq("api_id", apiId).eq("bucket_hour", bucketHour));
    }

    @Override
    public void saveHourly(DataServiceCallLogHourlyPO hourly) {
        DataServiceCallLogHourlyPO existing = queryHourly(
                hourly.getProjectCode(), hourly.getApiId(), hourly.getBucketHour());
        if (existing == null) {
            hourlyMapper.insert(hourly);
            return;
        }
        hourlyMapper.update(hourly, new UpdateWrapper<DataServiceCallLogHourlyPO>()
                .eq("project_code", hourly.getProjectCode())
                .eq("api_id", hourly.getApiId())
                .eq("bucket_hour", hourly.getBucketHour()));
    }

    @Override
    public int deleteRawBetween(Long projectCode, Date start, Date end) {
        QueryWrapper<DataServiceCallLogPO> wrapper = new QueryWrapper<DataServiceCallLogPO>()
                .ge("create_time", start).lt("create_time", end);
        if (projectCode != null) {
            wrapper.eq("project_code", projectCode);
        }
        return mybatisMapper.delete(wrapper);
    }

    @Override
    public int deleteHourlyBefore(Date cutoff) {
        return hourlyMapper.delete(new QueryWrapper<DataServiceCallLogHourlyPO>().lt("bucket_hour", cutoff));
    }

    @Override
    public Date queryOldestRawTime(Long projectCode) {
        QueryWrapper<DataServiceCallLogPO> wrapper = new QueryWrapper<DataServiceCallLogPO>()
                .select("MIN(create_time) AS create_time");
        if (projectCode != null) {
            wrapper.eq("project_code", projectCode);
        }
        List<DataServiceCallLogPO> rows = mybatisMapper.selectList(wrapper);
        if (rows == null || rows.isEmpty() || rows.get(0) == null) {
            return null;
        }
        return rows.get(0).getCreateTime();
    }

    @Override
    public List<DataServiceCallLogPO> queryRawHour(Date start, Date end) {
        return mybatisMapper.selectList(new QueryWrapper<DataServiceCallLogPO>()
                .ge("create_time", start).lt("create_time", end));
    }

    @Override
    public void deleteRawHour(Date start, Date end) {
        mybatisMapper.delete(new QueryWrapper<DataServiceCallLogPO>()
                .ge("create_time", start).lt("create_time", end));
    }
}
