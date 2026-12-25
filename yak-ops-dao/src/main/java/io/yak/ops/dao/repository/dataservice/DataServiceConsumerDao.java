package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceConsumerPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface DataServiceConsumerDao extends IDao<DataServiceConsumerPO> {

    List<DataServiceConsumerPO> queryByProject(long projectCode);

    DataServiceConsumerPO queryByIdAndProject(long consumerId, long projectCode);

    boolean existsName(long projectCode, String name, Long excludeId);

    List<Long> queryGrantedApiIds(long consumerId);

    boolean hasGrant(long consumerId, long apiId);

    boolean hasAnyGrantForApiInProject(long apiId, long projectCode);

    void replaceGrants(long consumerId, List<Long> apiIds);

    void deleteGrants(long consumerId);

    void deleteGrantsByApiId(long apiId);
}
