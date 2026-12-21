package io.yak.ops.server.master.engine.workflow.trigger;

import io.yak.ops.extract.base.serialize.JsonSerializer;
import io.yak.ops.extract.master.transportor.workflow.WorkflowBackfillTriggerRequest;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WorkflowBackfillTimeTest {

    @Test
    void rpcKeepsTheOffsetDuringTheRepeatedHourAndAcceptsLegacyRequests() {
        WorkflowBackfillTriggerRequest request = WorkflowBackfillTriggerRequest.builder()
                .backfillTimeList(Collections.singletonList("2026-11-01 06:30:00"))
                .build();
        Assertions.assertEquals(LocalDateTime.parse("2026-11-01T06:30"),
                WorkflowBackfillTrigger.firstFire(request).toLocalDateTime());
        request.setZonedBackfillTimes(Collections.singletonList("2026-11-01T01:30-05:00[America/New_York]"));
        WorkflowBackfillTriggerRequest copy =
                JsonSerializer.deserialize(JsonSerializer.serialize(request), WorkflowBackfillTriggerRequest.class);
        Assertions.assertEquals(Instant.parse("2026-11-01T06:30:00Z"), WorkflowBackfillTrigger.firstFire(copy).toInstant());
        Assertions.assertEquals("America/New_York", WorkflowBackfillTrigger.firstFire(copy).getZone().getId());
    }
}
