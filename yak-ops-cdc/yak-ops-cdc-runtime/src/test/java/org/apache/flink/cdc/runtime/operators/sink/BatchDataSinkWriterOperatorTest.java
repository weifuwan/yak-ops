package org.apache.flink.cdc.runtime.operators.sink;

import org.apache.flink.api.connector.sink2.Sink;
import org.apache.flink.api.connector.sink2.SinkWriter;
import org.apache.flink.cdc.common.event.Event;
import org.apache.flink.cdc.common.event.FlushEvent;
import org.apache.flink.cdc.common.event.SchemaChangeEventType;
import org.apache.flink.cdc.runtime.operators.sink.exception.SinkWrapperException;
import org.apache.flink.runtime.jobgraph.OperatorID;
import org.apache.flink.streaming.api.operators.StreamingRuntimeContext;
import org.apache.flink.streaming.runtime.streamrecord.StreamRecord;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BatchDataSinkWriterOperatorTest {

    @Test
    void flushesBeforeAcknowledgingSchemaChange() throws Exception {
        BatchDataSinkWriterOperator<Object> operator = newOperator();
        SinkWriter<Event> sinkWriter = mock(SinkWriter.class);
        SchemaEvolutionClient schemaEvolutionClient = mock(SchemaEvolutionClient.class);
        setField(operator, "copySinkWriter", sinkWriter);
        setField(operator, "schemaEvolutionClient", schemaEvolutionClient);
        setRuntimeContext(operator, 2);

        FlushEvent event =
                new FlushEvent(7, Collections.emptyList(), SchemaChangeEventType.CREATE_TABLE);
        operator.processElement(new StreamRecord<>(event));

        var order = inOrder(schemaEvolutionClient, sinkWriter);
        order.verify(schemaEvolutionClient).registerSubtask(2);
        order.verify(sinkWriter).flush(false);
        order.verify(schemaEvolutionClient).notifyFlushSuccess(2, 7);
    }

    @Test
    void doesNotAcknowledgeWhenFlushFails() throws Exception {
        BatchDataSinkWriterOperator<Object> operator = newOperator();
        SinkWriter<Event> sinkWriter = mock(SinkWriter.class);
        SchemaEvolutionClient schemaEvolutionClient = mock(SchemaEvolutionClient.class);
        setField(operator, "copySinkWriter", sinkWriter);
        setField(operator, "schemaEvolutionClient", schemaEvolutionClient);
        setRuntimeContext(operator, 2);
        doThrow(new IOException("flush failed")).when(sinkWriter).flush(false);

        FlushEvent event =
                new FlushEvent(7, Collections.emptyList(), SchemaChangeEventType.CREATE_TABLE);

        assertThrows(
                SinkWrapperException.class,
                () -> operator.processElement(new StreamRecord<>(event)));
        verify(schemaEvolutionClient).registerSubtask(2);
        verify(schemaEvolutionClient, never()).notifyFlushSuccess(2, 7);
    }

    @SuppressWarnings("unchecked")
    private static BatchDataSinkWriterOperator<Object> newOperator() {
        return new BatchDataSinkWriterOperator<>(mock(Sink.class), null, null, new OperatorID());
    }

    private static void setRuntimeContext(
            BatchDataSinkWriterOperator<?> operator, int subtaskIndex) throws Exception {
        StreamingRuntimeContext runtimeContext = mock(StreamingRuntimeContext.class);
        when(runtimeContext.getIndexOfThisSubtask()).thenReturn(subtaskIndex);
        setField(operator, "runtimeContext", runtimeContext);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }
}
