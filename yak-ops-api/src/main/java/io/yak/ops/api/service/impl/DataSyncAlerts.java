package io.yak.ops.api.service.impl;

import io.yak.ops.api.dto.datasync.DataSyncTaskRequest;
import io.yak.ops.api.enums.Status;
import io.yak.ops.api.exceptions.ServiceException;
import io.yak.ops.common.enums.WarningType;

import java.util.Locale;
import java.util.function.Consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Alert metadata is versioned independently of the compiled pipeline. */
final class DataSyncAlerts {

    private static final String TYPE = "warningType";
    private static final String GROUP = "warningGroupId";
    private static final String REVISION = "alertRevision";

    private DataSyncAlerts() {
    }

    static ObjectNode preserve(JsonNode parameters, JsonNode previous) {
        ObjectNode result = parameters.deepCopy();
        for (String key : new String[]{TYPE, GROUP, REVISION}) {
            if (previous.has(key)) {
                result.set(key, previous.get(key));
            }
        }
        return result;
    }

    static JsonNode merge(JsonNode parameters, JsonNode previous, DataSyncTaskRequest request,
                          Consumer<Integer> validateGroup) {
        if (request.getWarningType() == null) {
            if (previous == null) {
                return parameters;
            }
            return preserve(parameters, previous);
        }
        ObjectNode result = parameters.deepCopy();
        if (previous != null) {
            int revision = previous.path(REVISION).asInt(0);
            if (!Integer.valueOf(revision).equals(request.getExpectedAlertRevision())) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "expectedAlertRevision");
            }
            result.put(REVISION, revision + 1);
        }
        WarningType type = WarningType.of(request.getWarningType().trim().toLowerCase(Locale.ROOT));
        if (type == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, TYPE);
        }
        Integer group = request.getWarningGroupId();
        if (type == WarningType.NONE) {
            if (group != null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, GROUP);
            }
            result.remove(GROUP);
        } else {
            if (group == null || group <= 0) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, GROUP);
            }
            validateGroup.accept(group);
            result.put(GROUP, group);
        }
        result.put(TYPE, type.name());
        return result;
    }
}
