package io.yak.ops.dataservice.service;

import io.yak.ops.dataservice.api.dto.DataServiceSqlPrecheckRequest;

import java.util.Map;

public interface DataServicePrecheckService {

    Map<String, Object> precheck(long projectCode, DataServiceSqlPrecheckRequest request);
}
