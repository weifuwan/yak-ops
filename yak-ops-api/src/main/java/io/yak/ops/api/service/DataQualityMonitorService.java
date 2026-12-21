package io.yak.ops.api.service;

import io.yak.ops.api.dto.dataquality.DataQualityMonitorRequest;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityMonitorVO;
import io.yak.ops.api.vo.DataQualityTaskParamsVO;
import io.yak.ops.common.enums.DataQualityCheckResult;
import io.yak.ops.dao.entity.User;

public interface DataQualityMonitorService {

    PageInfo<DataQualityMonitorVO> listMonitors(User user, long projectCode, int pageNo, int pageSize,
                                                String keyword, Boolean enabled,
                                                DataQualityCheckResult lastResult,
                                                String dimensionTableId);

    DataQualityMonitorVO getMonitor(User user, long projectCode, long monitorId);

    DataQualityMonitorVO createMonitor(User user, long projectCode, DataQualityMonitorRequest request);

    DataQualityMonitorVO updateMonitor(User user, long projectCode, long monitorId,
                                       DataQualityMonitorRequest request);

    DataQualityMonitorVO enableMonitor(User user, long projectCode, long monitorId);

    DataQualityMonitorVO disableMonitor(User user, long projectCode, long monitorId);

    DataQualityExecutionVO runMonitor(User user, long projectCode, long monitorId);

    void deleteMonitor(User user, long projectCode, long monitorId);

    DataQualityTaskParamsVO getTaskParams(User user, long projectCode, long monitorId);
}
