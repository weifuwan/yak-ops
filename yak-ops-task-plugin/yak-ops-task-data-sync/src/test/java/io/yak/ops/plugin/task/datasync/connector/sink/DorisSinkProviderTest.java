package io.yak.ops.plugin.task.datasync.connector.sink;

import io.yak.ops.plugin.datasource.api.datasource.DataSourceProcessor;
import io.yak.ops.plugin.datasource.api.utils.DataSourceUtils;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.plugin.task.api.parameters.resource.DataSourceParameters;
import io.yak.ops.plugin.task.datasync.execution.ExecutionMode;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.enums.DbType;

import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class DorisSinkProviderTest {

    @Test
    void shouldPassEmptyPasswordToDorisConnector() {
        assertPasswordOption("", "");
    }

    @Test
    void shouldPassDecodedPasswordToDorisConnector() {
        assertPasswordOption("encoded-password", "plain-password");
    }

    @Test
    void shouldNormalizeNullPasswordToEmptyString() {
        assertPasswordOption(null, null);
    }

    @Test
    void shouldConfigureBatchModeFromExecutionMode() {
        DorisSinkProvider provider = new DorisSinkProvider();

        Assertions.assertEquals(
                "true", provider.executionOptions(ExecutionMode.BATCH).get("sink.enable.batch-mode"));
        Assertions.assertEquals(
                "false", provider.executionOptions(ExecutionMode.STREAMING).get("sink.enable.batch-mode"));
    }

    private void assertPasswordOption(String storedPassword, String decodedPassword) {
        DataSourceParameters sink = new DataSourceParameters();
        sink.setType(DbType.DORIS);
        sink.setConnectionParams("{}");

        DataSourceProcessor processor = Mockito.mock(DataSourceProcessor.class);
        BaseConnectionParam connectionParam = Mockito.mock(BaseConnectionParam.class);
        Mockito.when(processor.createConnectionParams("{}")).thenReturn(connectionParam);
        Mockito.when(connectionParam.getUser()).thenReturn("root");
        Mockito.when(connectionParam.getAddress()).thenReturn("172.16.2.80:9030");
        Mockito.when(connectionParam.getPassword()).thenReturn(storedPassword);
        Mockito.when(processor.getJdbcUrl(connectionParam))
                .thenReturn("jdbc:mysql://172.16.2.80:9030");

        try (MockedStatic<DataSourceUtils> dataSourceUtils = Mockito.mockStatic(DataSourceUtils.class);
                MockedStatic<PasswordUtils> passwordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            dataSourceUtils.when(() -> DataSourceUtils.getDatasourceProcessor(DbType.DORIS))
                    .thenReturn(processor);
            passwordUtils.when(() -> PasswordUtils.decodePassword(storedPassword))
                    .thenReturn(decodedPassword);

            Map<String, String> options = new DorisSinkProvider().connectionOptions(sink);

            Assertions.assertTrue(options.containsKey("password"));
            Assertions.assertEquals(
                    decodedPassword == null ? "" : decodedPassword,
                    options.get("password"));
        }
    }
}
