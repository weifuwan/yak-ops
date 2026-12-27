package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceAlertRulePO;
import io.yak.ops.dao.repository.IDao;

import java.util.Date;
import java.util.List;

public interface DataServiceAlertRuleDao extends IDao<DataServiceAlertRulePO> {

    List<DataServiceAlertRulePO> queryByApi(long projectCode, long apiId);

    List<DataServiceAlertRulePO> queryEnabledByApi(long projectCode, long apiId);

    DataServiceAlertRulePO queryByIdAndApi(long id, long apiId);

    int markTriggeredIfReady(long id, Date now, Date cooldownCutoff);

    int deleteByApiId(long apiId);
}
