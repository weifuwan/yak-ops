package io.yak.ops.dao.repository.dataservice;

public interface DataServiceRateWindowDao {

    boolean tryAcquire(long apiKeyId, long windowMinute, int limitPerMinute);

    void deleteForKey(long apiKeyId);

    int deleteBefore(long windowMinute);
}
