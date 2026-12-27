package io.yak.ops.dao.repository.impl.dataservice;

import io.yak.ops.dao.entity.DataServiceRateWindowPO;
import io.yak.ops.dao.mapper.DataServiceRateWindowMapper;
import io.yak.ops.dao.repository.dataservice.DataServiceRateWindowDao;

import java.util.Date;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;

import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Repository
public class DataServiceRateWindowDaoImpl implements DataServiceRateWindowDao {

    private static final int MAX_CAS_ATTEMPTS = 32;

    private final DataServiceRateWindowMapper mapper;

    public DataServiceRateWindowDaoImpl(@NonNull DataServiceRateWindowMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public boolean tryAcquire(long apiKeyId, long windowMinute, int limitPerMinute) {
        for (int attempt = 0; attempt < MAX_CAS_ATTEMPTS; attempt++) {
            Integer current = currentCount(apiKeyId, windowMinute);
            if (current == null) {
                DataServiceRateWindowPO row = new DataServiceRateWindowPO();
                row.setApiKeyId(apiKeyId);
                row.setWindowMinute(windowMinute);
                row.setRequestCount(1);
                row.setUpdateTime(new Date());
                try {
                    mapper.insert(row);
                    return true;
                } catch (DuplicateKeyException concurrentInsert) {
                    continue;
                }
            }
            if (current >= limitPerMinute) {
                return false;
            }
            int updated = mapper.update(null, new UpdateWrapper<DataServiceRateWindowPO>()
                    .eq("api_key_id", apiKeyId)
                    .eq("window_minute", windowMinute)
                    .eq("request_count", current)
                    .setSql("request_count = request_count + 1, update_time = CURRENT_TIMESTAMP"));
            if (updated == 1) {
                return true;
            }
        }
        log.warn("Data Service rate-limit CAS contention exceeded: apiKeyId={}, windowMinute={}",
                apiKeyId, windowMinute);
        throw new IllegalStateException("数据服务全局限流状态竞争过高，请稍后重试");
    }

    @Override
    public void deleteForKey(long apiKeyId) {
        mapper.delete(new QueryWrapper<DataServiceRateWindowPO>().eq("api_key_id", apiKeyId));
    }

    @Override
    public int deleteBefore(long windowMinute) {
        return mapper.delete(new QueryWrapper<DataServiceRateWindowPO>().lt("window_minute", windowMinute));
    }

    private Integer currentCount(long apiKeyId, long windowMinute) {
        DataServiceRateWindowPO row = mapper.selectOne(new QueryWrapper<DataServiceRateWindowPO>()
                .eq("api_key_id", apiKeyId).eq("window_minute", windowMinute));
        return row == null ? null : row.getRequestCount();
    }
}
