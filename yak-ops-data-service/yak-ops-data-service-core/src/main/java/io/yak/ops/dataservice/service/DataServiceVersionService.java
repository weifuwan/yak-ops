package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.vo.DataServiceVersionDiffVO;
import io.yak.ops.dataservice.api.vo.DataServiceVersionVO;

import java.util.List;

public interface DataServiceVersionService {

    List<DataServiceVersionVO> listVersions(long projectCode, long apiId);

    DataServiceVersionVO getVersion(long projectCode, long apiId, long versionId);

    DataServiceVersionVO publish(long projectCode, long apiId);

    DataServiceVersionVO rollback(long projectCode, long apiId, long versionId);

    void takeOffline(long projectCode, long apiId);

    void bringOnline(long projectCode, long apiId);

    List<DataServiceVersionDiffVO> compare(long projectCode, long apiId,
                                           Long leftVersionId, Long rightVersionId);

    void deleteForApi(long apiId);
}
