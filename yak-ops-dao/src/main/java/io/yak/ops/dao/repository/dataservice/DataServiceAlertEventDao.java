package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceAlertEventPO;
import io.yak.ops.dao.repository.IDao;

import java.util.Date;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public interface DataServiceAlertEventDao extends IDao<DataServiceAlertEventPO> {

    IPage<DataServiceAlertEventPO> queryPage(Page<DataServiceAlertEventPO> page, long projectCode,
                                             Long apiId, Boolean acknowledged);

    long countUnread(long projectCode, Long apiId);

    DataServiceAlertEventPO queryByIdAndProject(long id, long projectCode);

    int acknowledge(long id, long projectCode, Date now);

    int acknowledgeAll(long projectCode, Long apiId, Date now);

    int updateWebhookResult(long id, String status, String error);

    int deleteByApiId(long apiId);
}
