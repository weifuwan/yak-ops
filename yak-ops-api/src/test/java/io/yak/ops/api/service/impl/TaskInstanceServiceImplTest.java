package io.yak.ops.api.service.impl;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.yak.ops.api.service.DataSyncInstanceActionPolicy;
import io.yak.ops.api.service.TaskGroupQueueService;
import io.yak.ops.dao.entity.TaskInstance;
import io.yak.ops.dao.repository.TaskInstanceContextDao;
import io.yak.ops.dao.repository.TaskInstanceDao;
import io.yak.ops.common.enums.ContextType;
import io.yak.ops.service.datasync.DataSyncExecutionReportService;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskInstanceServiceImplTest {

    @Mock
    private TaskInstanceDao taskInstanceDao;
    @Mock
    private TaskInstanceContextDao taskInstanceContextDao;
    @Mock
    private TaskGroupQueueService taskGroupQueueService;
    @Mock
    private DataSyncExecutionReportService dataSyncExecutionReportService;

    @InjectMocks
    private TaskInstanceServiceImpl service;

    @Test
    void deletesDataSyncExecutionArtifactsWithWorkflowTaskInstances() {
        TaskInstance dataSyncInstance = TaskInstance.builder()
                .id(101)
                .taskType("DATA_SYNC")
                .build();
        TaskInstance sqlInstance = TaskInstance.builder()
                .id(102)
                .taskType("SQL")
                .build();
        when(taskInstanceDao.queryByWorkflowInstanceId(200))
                .thenReturn(Arrays.asList(dataSyncInstance, sqlInstance));

        service.deleteByWorkflowInstanceId(200);

        verify(taskInstanceContextDao).deleteByTaskInstanceIdAndContextType(
                101, ContextType.DEPENDENT_RESULT_CONTEXT);
        verify(taskInstanceContextDao).deleteByTaskInstanceIdAndContextType(
                102, ContextType.DEPENDENT_RESULT_CONTEXT);
        verify(taskGroupQueueService).deleteByWorkflowInstanceId(200);
        verify(taskInstanceDao).deleteByWorkflowInstanceId(200);
        verify(dataSyncExecutionReportService).deleteByTaskInstanceIds(Collections.singletonList(101));
        verifyNoMoreInteractions(dataSyncExecutionReportService);
    }
}
