package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceApiVersionPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface DataServiceApiVersionDao extends IDao<DataServiceApiVersionPO> {

    List<DataServiceApiVersionPO> queryByApiId(long apiId);

    List<DataServiceApiVersionPO> queryByProject(long projectCode);

    DataServiceApiVersionPO queryByIdAndApi(long id, long apiId);

    DataServiceApiVersionPO queryLatest(long apiId);

    DataServiceApiVersionPO queryPublishedByPath(String path);

    long countPublishedPathExcludingApi(String path, long excludeApiId);

    int archiveActiveByApi(long apiId);

    int deleteByApiId(long apiId);
}
