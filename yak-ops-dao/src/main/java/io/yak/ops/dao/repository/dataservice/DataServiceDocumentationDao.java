package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceDocumentationPO;
import io.yak.ops.dao.repository.IDao;

public interface DataServiceDocumentationDao extends IDao<DataServiceDocumentationPO> {

    DataServiceDocumentationPO queryByApiId(long apiId);

    void deleteByApiId(long apiId);
}
