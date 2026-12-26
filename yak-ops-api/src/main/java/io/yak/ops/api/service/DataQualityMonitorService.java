package io.yak.ops.api.service;

import io.yak.ops.api.dto.dataquality.DataQualityMonitorRequest;
import io.yak.ops.api.utils.PageInfo;
import io.yak.ops.api.vo.DataQualityExecutionVO;
import io.yak.ops.api.vo.DataQualityMonitorVO;
import io.yak.ops.dao.entity.User;

import java.time.LocalDate;

public interface DataQualityMonitorService {

    PageInfo<DataQualityMonitorVO> listMonitors(User user, long projectCode, int pageNo, int pageSize,
                                                String keyword, String tableKeyword, Integer datasourceId,
                                                String owner, String dimensionTableId, Long tagId);

    DataQualityMonitorVO getMonitor(User user, long projectCode, long id);

    DataQualityMonitorVO createMonitor(User user, long projectCode, DataQualityMonitorRequest request);

    DataQualityMonitorVO updateMonitor(User user, long projectCode, long id, DataQualityMonitorRequest request);

    void attachGeneratedRule(User user, long projectCode, long monitorId, long ruleId);

    void deleteMonitor(User user, long projectCode, long id);

    DataQualityExecutionVO runMonitor(User user, long projectCode, long id, LocalDate businessDate);
}
