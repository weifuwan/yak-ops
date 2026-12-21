package io.yak.ops.service.dataquality;

import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;

/** Persists Worker quality reports and reconciles executions that never reported. */
public interface DataQualityExecutionReportService {

    DataQualityReportAck acceptReport(DataQualityReportRequest request);

    void finalizeUnreported(int taskInstanceId, String reason);
}
