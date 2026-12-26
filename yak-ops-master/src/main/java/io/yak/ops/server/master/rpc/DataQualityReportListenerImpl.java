package io.yak.ops.server.master.rpc;

import io.yak.ops.extract.master.IDataQualityReportListener;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;
import io.yak.ops.service.dataquality.DataQualityExecutionReportService;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Receives Worker quality reports and delegates persistence to the shared service layer. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataQualityReportListenerImpl implements IDataQualityReportListener {

    private final DataQualityExecutionReportService reportService;

    @Override
    public DataQualityReportAck publishReport(DataQualityReportRequest request) {
        DataQualityReportAck ack = reportService.acceptReport(request);
        if (!ack.isAccepted()) {
            log.warn("Rejected DATA_QUALITY report, taskInstanceId={}, reportType={}, result={}, message={}",
                    request == null ? null : request.getTaskInstanceId(),
                    request == null ? null : request.getReportType(),
                    ack.getResult(), ack.getMessage());
        }
        return ack;
    }
}
