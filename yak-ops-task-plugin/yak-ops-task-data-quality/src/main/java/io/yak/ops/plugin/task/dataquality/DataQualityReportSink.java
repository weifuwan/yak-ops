package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;

/** Minimal Worker-side report publisher boundary. */
public interface DataQualityReportSink {

    DataQualityReportAck publish(DataQualityReportRequest request) throws Exception;
}
