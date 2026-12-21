package io.yak.ops.api.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

import io.yak.ops.api.audit.OperatorLog;
import io.yak.ops.api.audit.enums.AuditType;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

import io.swagger.v3.oas.annotations.Operation;

class DataQualityControllerAuditTest {

    @Test
    void writeEndpointsUseExistingAuditAspect() {
        assertAudit("createMonitor", AuditType.DATA_QUALITY_MONITOR_CREATE);
        assertAudit("updateMonitor", AuditType.DATA_QUALITY_MONITOR_UPDATE);
        assertAudit("enableMonitor", AuditType.DATA_QUALITY_MONITOR_ENABLE);
        assertAudit("disableMonitor", AuditType.DATA_QUALITY_MONITOR_DISABLE);
        assertAudit("runMonitor", AuditType.DATA_QUALITY_MONITOR_RUN);
        assertAudit("deleteMonitor", AuditType.DATA_QUALITY_MONITOR_DELETE);
        assertAudit("createTemplate", AuditType.DATA_QUALITY_TEMPLATE_CREATE);
        assertAudit("updateTemplate", AuditType.DATA_QUALITY_TEMPLATE_UPDATE);
        assertAudit("deleteTemplate", AuditType.DATA_QUALITY_TEMPLATE_DELETE);
        assertAudit("createTemplateFolder", AuditType.DATA_QUALITY_TEMPLATE_FOLDER_CREATE);
        assertAudit("updateTemplateFolder", AuditType.DATA_QUALITY_TEMPLATE_FOLDER_UPDATE);
        assertAudit("deleteTemplateFolder", AuditType.DATA_QUALITY_TEMPLATE_FOLDER_DELETE);
    }

    private static void assertAudit(String methodName, AuditType expected) {
        for (Method method : DataQualityController.class.getDeclaredMethods()) {
            if (!method.getName().equals(methodName)) {
                continue;
            }
            OperatorLog annotation = method.getAnnotation(OperatorLog.class);
            assertNotNull(annotation);
            assertNotNull(method.getAnnotation(Operation.class));
            assertEquals(expected, annotation.auditType());
            return;
        }
        fail("No such controller method: " + methodName);
    }
}
