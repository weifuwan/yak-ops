package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceLogQuery;
import io.yak.ops.dataservice.api.vo.DataServiceInvocationRecordVO;
import io.yak.ops.dataservice.api.vo.DataServiceOverviewVO;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;

public interface DataServiceObservabilityService {

    List<DataServiceInvocationRecordVO> recentLogs(long projectCode, Long apiId, int limit);

    IPage<DataServiceInvocationRecordVO> pageLogs(long projectCode, DataServiceLogQuery query);

    DataServiceOverviewVO overview(long projectCode, String range);

    DataServiceOverviewVO apiOverview(long projectCode, long apiId, String range);

    void maintain();

    void maintainAt(Date now);
}
