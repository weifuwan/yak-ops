package io.yak.ops.service.dataquality;

import io.yak.ops.dao.entity.QualityExecutionPO;

import java.time.LocalDate;

/** Prepares immutable quality executions and their Worker parameter snapshots. */
public interface DataQualityMonitorExecutionService {

    QualityExecutionPO prepareManualExecution(long projectCode, long monitorId, String operatorName,
                                              LocalDate businessDate);

    QualityExecutionPO prepareWorkflowTaskExecution(long projectCode, long monitorId,
                                                    long workflowDefinitionCode, long taskCode,
                                                    Integer workflowInstanceId, Integer taskInstanceId,
                                                    java.util.Date businessDate, String operatorName);

    void markWorkflowInstance(long executionId, long projectCode, int workflowInstanceId);

    void markTriggerFailed(long executionId, long projectCode, String errorMessage);
}
