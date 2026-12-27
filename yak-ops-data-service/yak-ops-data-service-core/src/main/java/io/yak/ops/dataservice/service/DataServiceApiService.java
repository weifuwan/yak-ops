package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceApiRequest;
import io.yak.ops.dataservice.api.vo.DataServiceApiVO;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;

public interface DataServiceApiService {

    IPage<DataServiceApiVO> listApis(long projectCode, String keyword, Boolean enabled,
                                     String authMode, int pageNo, int pageSize);

    IPage<DataServiceApiVO> listApis(long projectCode, String keyword, Boolean enabled,
                                     String authMode, String directory, String viewer,
                                     boolean includePrivate, int pageNo, int pageSize);

    List<String> listDirectories(long projectCode, String viewer, boolean includePrivate);

    boolean isApiVisible(long projectCode, long apiId, String viewer, boolean projectAdmin);

    List<DataServiceApiVO> listAllApis(long projectCode);

    DataServiceApiVO getApi(long projectCode, long id);

    DataServiceApiVO createApi(long projectCode, DataServiceApiRequest request);

    DataServiceApiVO updateApi(long projectCode, long id, DataServiceApiRequest request);

    DataServiceApiVO setEnabled(long projectCode, long id, boolean enabled);

    void deleteApi(long projectCode, long id);
}
