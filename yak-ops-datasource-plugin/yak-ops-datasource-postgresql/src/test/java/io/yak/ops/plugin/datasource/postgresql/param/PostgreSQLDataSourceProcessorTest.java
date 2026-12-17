package io.yak.ops.plugin.datasource.postgresql.param;

import static io.yak.ops.plugin.datasource.api.constants.DataSourceConstants.ORG_POSTGRESQL_DRIVER;
import static io.yak.ops.plugin.datasource.api.constants.DataSourceConstants.POSTGRESQL_VALIDATION_QUERY;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.datasource.api.catalog.CatalogPath;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.spi.enums.DbType;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import com.google.common.collect.ImmutableMap;

@ExtendWith(MockitoExtension.class)
public class PostgreSQLDataSourceProcessorTest {

    private PostgreSQLDataSourceProcessor postgreSqlDatasourceProcessor = new PostgreSQLDataSourceProcessor();

    @Test
    public void testCreateConnectionParams() {
        Map<String, String> props = new HashMap<>();
        props.put("serverTimezone", "utc");
        PostgreSQLDataSourceParamDTO postgreSqlDatasourceParamDTO = new PostgreSQLDataSourceParamDTO();
        postgreSqlDatasourceParamDTO.setUserName("root");
        postgreSqlDatasourceParamDTO.setPassword("123456");
        postgreSqlDatasourceParamDTO.setHost("localhost");
        postgreSqlDatasourceParamDTO.setPort(3308);
        postgreSqlDatasourceParamDTO.setDatabase("default");
        postgreSqlDatasourceParamDTO.setOther(props);
        try (MockedStatic<PasswordUtils> mockedStaticPasswordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            mockedStaticPasswordUtils.when(() -> PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("test");
            PostgreSQLConnectionParam connectionParams = (PostgreSQLConnectionParam) postgreSqlDatasourceProcessor
                    .createConnectionParams(postgreSqlDatasourceParamDTO);
            Assertions.assertEquals("jdbc:postgresql://localhost:3308", connectionParams.getAddress());
            Assertions.assertEquals("jdbc:postgresql://localhost:3308/default", connectionParams.getJdbcUrl());
            Assertions.assertEquals("root", connectionParams.getUser());
        }
    }

    @Test
    public void testCreateConnectionParams2() {
        String connectionJson =
                "{\"user\":\"root\",\"password\":\"123456\",\"address\":\"jdbc:postgresql://localhost:3308\""
                        + ",\"database\":\"default\",\"jdbcUrl\":\"jdbc:postgresql://localhost:3308/default\"}";
        PostgreSQLConnectionParam connectionParams = (PostgreSQLConnectionParam) postgreSqlDatasourceProcessor
                .createConnectionParams(connectionJson);
        Assertions.assertNotNull(connectionParams);
        Assertions.assertEquals("root", connectionParams.getUser());
    }

    @Test
    public void testCatalogConnectionCannotSwitchAwayFromConfiguredDatabase() {
        PostgreSQLConnectionParam connectionParam = new PostgreSQLConnectionParam();
        connectionParam.setDatabase("chat2db_demo");
        CatalogPath path = new CatalogPath(null, "another_database", "public", null, null);

        Assertions.assertThrows(IllegalArgumentException.class,
                () -> postgreSqlDatasourceProcessor.getConnection(connectionParam, path));
    }

    @Test
    public void testGetDatasourceDriver() {
        Assertions.assertEquals(ORG_POSTGRESQL_DRIVER, postgreSqlDatasourceProcessor.getDatasourceDriver());
    }

    @Test
    public void testGetJdbcUrl() {
        PostgreSQLConnectionParam postgreSqlConnectionParam = new PostgreSQLConnectionParam();
        postgreSqlConnectionParam.setJdbcUrl("jdbc:postgresql://localhost:3308/default");
        ImmutableMap<String, String> map = new ImmutableMap.Builder<String, String>()
                .put("other", "other")
                .build();
        postgreSqlConnectionParam.setOther(map);

        String jdbcUrl = postgreSqlDatasourceProcessor.getJdbcUrl(postgreSqlConnectionParam);
        Assertions.assertEquals("jdbc:postgresql://localhost:3308/default?other=other", jdbcUrl);

    }

    @Test
    public void testDefaultSchemaRoundTripAndJdbcUrl() {
        PostgreSQLDataSourceParamDTO dto = (PostgreSQLDataSourceParamDTO) postgreSqlDatasourceProcessor
                .castDatasourceParamDTO("{\"host\":\"localhost\",\"port\":5432,\"database\":\"warehouse\","
                        + "\"userName\":\"postgres\",\"password\":\"test\",\"schema\":\" ods \","
                        + "\"other\":{\"currentSchema\":\"legacy\",\"sslmode\":\"require\"}}");
        try (MockedStatic<PasswordUtils> passwordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            passwordUtils.when(() -> PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("encoded");
            PostgreSQLConnectionParam connection = (PostgreSQLConnectionParam) postgreSqlDatasourceProcessor
                    .createConnectionParams(dto);
            String json = JSONUtils.toJsonString(connection);
            PostgreSQLDataSourceParamDTO restored = (PostgreSQLDataSourceParamDTO) postgreSqlDatasourceProcessor
                    .createDatasourceParamDTO(json);

            Assertions.assertEquals("ods", restored.getSchema());
            Assertions.assertEquals("warehouse", restored.getDatabase());
            Assertions.assertEquals("legacy", dto.getOther().get("currentSchema"));
            Assertions.assertEquals("jdbc:postgresql://localhost:5432/warehouse?sslmode=require&currentSchema=ods",
                    postgreSqlDatasourceProcessor.getJdbcUrl(connection));
            Assertions.assertFalse(connection.getOther().containsKey("currentSchema"));
        }
    }

    @Test
    public void testBlankSchemaPreservesLegacyJdbcProperties() {
        PostgreSQLConnectionParam connection = new PostgreSQLConnectionParam();
        connection.setJdbcUrl("jdbc:postgresql://localhost:5432/warehouse");
        Assertions.assertEquals(connection.getJdbcUrl(), postgreSqlDatasourceProcessor.getJdbcUrl(connection));

        connection.setSchema(" ");
        connection.setOther(ImmutableMap.of("currentSchema", "legacy,public"));
        Assertions.assertEquals(connection.getJdbcUrl() + "?currentSchema=legacy,public",
                postgreSqlDatasourceProcessor.getJdbcUrl(connection));
    }

    @Test
    public void testDifferentDefaultSchemasUseDifferentConnectionPools() {
        PostgreSQLConnectionParam connection = new PostgreSQLConnectionParam();
        connection.setJdbcUrl("jdbc:postgresql://localhost:5432/warehouse");
        connection.setUser("postgres");
        connection.setPassword("encoded");
        try (MockedStatic<PasswordUtils> passwordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            passwordUtils.when(() -> PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("encoded");
            String legacyId = postgreSqlDatasourceProcessor.getDatasourceUniqueId(connection, DbType.POSTGRESQL);
            connection.setSchema("ods");
            String odsId = postgreSqlDatasourceProcessor.getDatasourceUniqueId(connection, DbType.POSTGRESQL);
            connection.setSchema("dwd");
            String dwdId = postgreSqlDatasourceProcessor.getDatasourceUniqueId(connection, DbType.POSTGRESQL);
            Assertions.assertNotEquals(legacyId, odsId);
            Assertions.assertNotEquals(odsId, dwdId);
            connection.setSchema("");
            Assertions.assertEquals(legacyId,
                    postgreSqlDatasourceProcessor.getDatasourceUniqueId(connection, DbType.POSTGRESQL));
        }
    }

    @Test
    public void testSchemaWithSpecialCharactersIsEncodedAsOneIdentifier() {
        PostgreSQLConnectionParam connection = new PostgreSQLConnectionParam();
        connection.setJdbcUrl("jdbc:postgresql://localhost:5432/warehouse");
        connection.setSchema("ODS&sslmode=disable");
        Assertions.assertEquals(connection.getJdbcUrl() + "?currentSchema=%22ODS%26sslmode%3Ddisable%22",
                postgreSqlDatasourceProcessor.getJdbcUrl(connection));
    }

    @Test
    public void testGetDbType() {
        Assertions.assertEquals(DbType.POSTGRESQL, postgreSqlDatasourceProcessor.getDbType());
    }

    @Test
    public void testGetValidationQuery() {
        Assertions.assertEquals(POSTGRESQL_VALIDATION_QUERY,
                postgreSqlDatasourceProcessor.getValidationQuery());
    }
}
