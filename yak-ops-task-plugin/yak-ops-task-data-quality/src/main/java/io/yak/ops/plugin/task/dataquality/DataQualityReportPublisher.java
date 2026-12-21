package io.yak.ops.plugin.task.dataquality;

import io.yak.ops.extract.base.client.Clients;
import io.yak.ops.extract.master.IDataQualityReportListener;
import io.yak.ops.extract.master.transportor.DataQualityReportAck;
import io.yak.ops.extract.master.transportor.DataQualityReportRequest;
import io.yak.ops.plugin.task.api.TaskExecutionContext;

import lombok.extern.slf4j.Slf4j;

/** Worker-to-Master RPC publisher with bounded retries. */
@Slf4j
public class DataQualityReportPublisher implements DataQualityReportSink {

    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_INTERVAL_MILLIS = 500L;

    private final TaskExecutionContext context;
    private final Transport transport;

    public DataQualityReportPublisher(TaskExecutionContext context) {
        this(context, DataQualityReportPublisher::publishRpc);
    }

    DataQualityReportPublisher(TaskExecutionContext context, Transport transport) {
        this.context = context;
        this.transport = transport;
    }

    @Override
    public DataQualityReportAck publish(DataQualityReportRequest request) throws Exception {
        String masterAddress = context == null ? null : context.getWorkflowInstanceHost();
        if (masterAddress == null || masterAddress.trim().isEmpty()) {
            throw new IllegalStateException("Master address is missing from task execution context");
        }
        Exception lastException = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                DataQualityReportAck ack = transport.publish(masterAddress, request);
                if (ack == null) {
                    throw new IllegalStateException("Master returned an empty quality report acknowledgement");
                }
                if (!ack.isAccepted()) {
                    throw new IllegalStateException("Master rejected quality report: " + ack.getMessage());
                }
                return ack;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw interrupted;
            } catch (Exception exception) {
                lastException = exception;
                if (attempt == MAX_ATTEMPTS) {
                    break;
                }
                log.warn("DATA_QUALITY report delivery failed, reportType={}, executionNo={}, attempt={}",
                        request.getReportType(), request.getExecutionNo(), attempt, exception);
                try {
                    Thread.sleep(RETRY_INTERVAL_MILLIS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw interrupted;
                }
            }
        }
        throw lastException == null
                ? new IllegalStateException("DATA_QUALITY report delivery failed")
                : lastException;
    }

    private static DataQualityReportAck publishRpc(String masterAddress, DataQualityReportRequest request) {
        return Clients.withService(IDataQualityReportListener.class)
                .withHost(masterAddress)
                .publishReport(request);
    }

    /** Transport seam used by tests. */
    @FunctionalInterface
    interface Transport {

        DataQualityReportAck publish(String masterAddress, DataQualityReportRequest request) throws Exception;
    }
}
