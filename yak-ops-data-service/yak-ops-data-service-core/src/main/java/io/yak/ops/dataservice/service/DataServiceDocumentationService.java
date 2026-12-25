package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceDocumentationRequest;
import io.yak.ops.dataservice.api.vo.DataServiceDocumentationVO;

import java.util.List;
import java.util.Map;

public interface DataServiceDocumentationService {

    DataServiceDocumentationVO get(long projectCode, long apiId);

    DataServiceDocumentationVO save(long projectCode, long apiId, DataServiceDocumentationRequest request);

    DataServiceDocumentationVO syncResponseFields(long projectCode, long apiId,
                                                  List<String> columns, Map<String, String> columnTypes);

    Map<String, Object> openApi(long projectCode, long apiId);

    void deleteForApi(long apiId);
}
