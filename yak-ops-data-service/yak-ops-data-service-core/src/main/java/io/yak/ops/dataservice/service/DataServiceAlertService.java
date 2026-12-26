package io.yak.ops.dataservice.service;

import io.yak.ops.dao.entity.DataServiceApiPO;
import io.yak.ops.dataservice.api.dto.DataServiceAlertEventQuery;
import io.yak.ops.dataservice.api.dto.DataServiceAlertRuleRequest;
import io.yak.ops.dataservice.api.vo.DataServiceAlertEventVO;
import io.yak.ops.dataservice.api.vo.DataServiceAlertRuleVO;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;

public interface DataServiceAlertService {

    List<DataServiceAlertRuleVO> listRules(long projectCode, long apiId);

    DataServiceAlertRuleVO createRule(long projectCode, long apiId, DataServiceAlertRuleRequest request);

    DataServiceAlertRuleVO updateRule(long projectCode, long apiId, long ruleId,
                                      DataServiceAlertRuleRequest request);

    void deleteRule(long projectCode, long apiId, long ruleId);

    IPage<DataServiceAlertEventVO> pageEvents(long projectCode, DataServiceAlertEventQuery query);

    long unreadCount(long projectCode, Long apiId);

    boolean acknowledgeEvent(long projectCode, long eventId);

    int acknowledgeAll(long projectCode, Long apiId);

    void evaluate(DataServiceApiPO definition);

    void deleteForApi(long apiId);
}
