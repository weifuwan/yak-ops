package io.yak.ops.plugin.task.datasync;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.task.api.TaskException;
import io.yak.ops.plugin.task.api.TaskExecutionContext;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.ObjectNode;

class DataSyncTaskTest {

    @Test
    void preservesPipelineValidationReasonDuringInitialization() {
        DataSyncParameters parameters = DataSyncParametersTest.valid();
        ((ObjectNode) parameters.getDefinition().path("source")).put("tables", "invalid-table-path");

        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskParams(JSONUtils.toJsonString(parameters));

        TaskException exception = assertThrows(
                TaskException.class, () -> new DataSyncTask(context).init());

        assertTrue(exception.getMessage().contains("source.tables"));
        assertNotNull(exception.getCause());
    }
}
