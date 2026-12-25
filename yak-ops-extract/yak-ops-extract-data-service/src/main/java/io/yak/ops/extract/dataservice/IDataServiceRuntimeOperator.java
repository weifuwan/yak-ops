package io.yak.ops.extract.dataservice;

import io.yak.ops.extract.base.RpcMethod;
import io.yak.ops.extract.base.RpcService;
import io.yak.ops.extract.dataservice.request.DataServiceRuntimeStatusRequest;
import io.yak.ops.extract.dataservice.request.DataServiceRuntimeStatusResponse;
import io.yak.ops.extract.dataservice.request.DataServiceTestRequest;
import io.yak.ops.extract.dataservice.request.DataServiceTestResponse;

@RpcService
public interface IDataServiceRuntimeOperator {

    @RpcMethod
    DataServiceRuntimeStatusResponse runtimeStatus(DataServiceRuntimeStatusRequest request);

    @RpcMethod
    DataServiceTestResponse test(DataServiceTestRequest request);
}
