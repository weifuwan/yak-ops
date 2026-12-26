package io.yak.ops.extract.master;

import io.yak.ops.extract.base.RpcMethod;
import io.yak.ops.extract.base.RpcService;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;

/** Dedicated Worker-to-Master endpoint for data quality execution evidence. */
@RpcService
public interface IDataQualityReportListener {

    @RpcMethod
    DataQualityReportAck publishReport(DataQualityReportRequest request);
}
