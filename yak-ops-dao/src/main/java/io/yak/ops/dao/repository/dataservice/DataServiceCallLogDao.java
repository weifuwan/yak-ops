package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceCallLogHourlyPO;
import io.yak.ops.dao.entity.DataServiceCallLogPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface DataServiceCallLogDao extends IDao<DataServiceCallLogPO> {

    List<DataServiceCallLogPO> queryRecent(Long projectCode, Long apiId, int limit);

    IPage<DataServiceCallLogPO> queryPageByProject(Page<DataServiceCallLogPO> page, long projectCode,
                                                   Long apiId, Long consumerId, String callerType,
                                                   Boolean success, String keyword, Long minDurationMs,
                                                   Date start, Date end);

    List<DataServiceCallLogPO> queryRawBetweenByConsumer(long projectCode, long consumerId,
                                                         Date start, Date end);

    long countByApiSince(long projectCode, long apiId, Date since);

    long countFailuresByApiSince(long projectCode, long apiId, Date since);

    long countServerFailuresByApiSince(long projectCode, long apiId, Date since);

    Double averageDurationMsSince(long projectCode, long apiId, Date since);

    List<DataServiceCallLogPO> queryRawBetween(Long projectCode, Long apiId, Date start, Date end);

    List<DataServiceCallLogHourlyPO> queryHourlyBetween(Long projectCode, Long apiId, Date start, Date end);

    DataServiceCallLogHourlyPO queryHourly(long projectCode, long apiId, Date bucketHour);

    void saveHourly(DataServiceCallLogHourlyPO hourly);

    int deleteRawBetween(Long projectCode, Date start, Date end);

    int deleteHourlyBefore(Date cutoff);

    Date queryOldestRawTime(Long projectCode);

    List<DataServiceCallLogPO> queryRawHour(Date start, Date end);

    void deleteRawHour(Date start, Date end);
}
