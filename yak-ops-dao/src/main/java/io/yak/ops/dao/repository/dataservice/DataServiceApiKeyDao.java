package io.yak.ops.dao.repository.dataservice;

import io.yak.ops.dao.entity.DataServiceApiKeyPO;
import io.yak.ops.dao.repository.IDao;

import java.util.List;

public interface DataServiceApiKeyDao extends IDao<DataServiceApiKeyPO> {

    List<DataServiceApiKeyPO> queryByApiId(long apiId);

    DataServiceApiKeyPO queryByApiIdAndId(long apiId, long keyId);

    DataServiceApiKeyPO queryByHash(String hash);

    List<DataServiceApiKeyPO> queryByConsumerId(long consumerId);

    DataServiceApiKeyPO queryByConsumerIdAndId(long consumerId, long keyId);

    List<DataServiceApiKeyPO> queryByConsumerIds(List<Long> consumerIds);

    void deleteByApiId(long apiId);

    void deleteByConsumerId(long consumerId);
}
