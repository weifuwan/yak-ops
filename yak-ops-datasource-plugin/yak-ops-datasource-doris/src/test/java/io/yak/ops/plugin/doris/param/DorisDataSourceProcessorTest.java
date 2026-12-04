package io.yak.ops.plugin.doris.param;

import io.yak.ops.plugin.datasource.api.constants.DataSourceConstants;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.spi.enums.DbType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class DorisDataSourceProcessorTest {

    private DorisDataSourceProcessor dorisDatasourceProcessor = new DorisDataSourceProcessor();

    @Test
    public void testCreateConnectionParams() {
        Map<String, String> props = new HashMap<>();
        props.put("serverTimezone", "utc");
        DorisDataSourceParamDTO dorisDatasourceParamDTO = new DorisDataSourceParamDTO();

        dorisDatasourceParamDTO.setUserName("root");
        dorisDatasourceParamDTO.setPassword("123456");
        dorisDatasourceParamDTO.setHost("localhost");
        dorisDatasourceParamDTO.setPort(3306);
        dorisDatasourceParamDTO.setDatabase("default");
        dorisDatasourceParamDTO.setOther(props);
        try (MockedStatic<PasswordUtils> mockedPasswordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            Mockito.when(PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("test");
            DorisConnectionParam connectionParams = (DorisConnectionParam) dorisDatasourceProcessor
                    .createConnectionParams(dorisDatasourceParamDTO);
            Assertions.assertEquals("jdbc:mysql:loadbalance://localhost:3306", connectionParams.getAddress());
            Assertions.assertEquals("jdbc:mysql:loadbalance://localhost:3306/default", connectionParams.getJdbcUrl());
            Assertions.assertEquals(8030, connectionParams.getHttpPort());
        }

        dorisDatasourceParamDTO.setUserName("root");
        dorisDatasourceParamDTO.setPassword("123456");
        dorisDatasourceParamDTO.setHost("localhost,localhost1");
        dorisDatasourceParamDTO.setPort(3306);
        dorisDatasourceParamDTO.setHttpPort(18030);
        dorisDatasourceParamDTO.setDatabase("default");
        dorisDatasourceParamDTO.setOther(props);
        try (MockedStatic<PasswordUtils> mockedPasswordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            Mockito.when(PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("test");
            DorisConnectionParam connectionParams = (DorisConnectionParam) dorisDatasourceProcessor
                    .createConnectionParams(dorisDatasourceParamDTO);
            Assertions.assertEquals(18030, connectionParams.getHttpPort());
            Assertions.assertEquals("jdbc:mysql:loadbalance://localhost:3306,localhost1:3306",
                    connectionParams.getAddress());
            Assertions.assertEquals("jdbc:mysql:loadbalance://localhost:3306,localhost1:3306/default",
                    connectionParams.getJdbcUrl());
        }
    }

    @Test
    public void restoresDorisFeHttpPortFromStoredConnectionParameters() {
        String connectionJson = "{\"user\":\"root\",\"password\":\"encoded\","
                + "\"address\":\"jdbc:mysql:loadbalance://localhost:9030\","
                + "\"database\":\"default\","
                + "\"jdbcUrl\":\"jdbc:mysql:loadbalance://localhost:9030/default\","
                + "\"httpPort\":18030}";
        DorisDataSourceParamDTO datasourceParam =
                (DorisDataSourceParamDTO) dorisDatasourceProcessor.createDatasourceParamDTO(connectionJson);
        Assertions.assertEquals(18030, datasourceParam.getHttpPort());
    }

    @Test
    public void defaultsDorisFeHttpPortForLegacyConnectionParameters() {
        String connectionJson = "{\"user\":\"root\",\"password\":\"encoded\","
                + "\"address\":\"jdbc:mysql:loadbalance://localhost:9030\","
                + "\"database\":\"default\","
                + "\"jdbcUrl\":\"jdbc:mysql:loadbalance://localhost:9030/default\"}";
        DorisDataSourceParamDTO datasourceParam =
                (DorisDataSourceParamDTO) dorisDatasourceProcessor.createDatasourceParamDTO(connectionJson);
        Assertions.assertEquals(8030, datasourceParam.getHttpPort());
    }

    @Test
    public void testCreateConnectionParams2() {
        String connectionJson = "{\"user\":\"root\",\"password\":\"123456\",\"address\":\"jdbc:mysql://localhost:3306\""
                + ",\"database\":\"default\",\"jdbcUrl\":\"jdbc:mysql://localhost:3306/default\"}";
        DorisConnectionParam connectionParams = (DorisConnectionParam) dorisDatasourceProcessor
                .createConnectionParams(connectionJson);
        Assertions.assertNotNull(connectionJson);
        Assertions.assertEquals("root", connectionParams.getUser());
    }

    @Test
    public void testGetDatasourceDriver() {
        Assertions.assertEquals(DataSourceConstants.COM_MYSQL_CJ_JDBC_DRIVER,
                dorisDatasourceProcessor.getDatasourceDriver());
    }

    @Test
    public void testGetJdbcUrl() {
        DorisConnectionParam dorisConnectionParam = new DorisConnectionParam();
        dorisConnectionParam.setJdbcUrl(
                "jdbc:mysql://localhost:3306/default?allowLoadLocalInfile=false&autoDeserialize=false&allowLocalInfile=false&allowUrlInLocalInfile=false");
        Assertions.assertEquals(
                "jdbc:mysql://localhost:3306/default?allowLoadLocalInfile=false&autoDeserialize=false&allowLocalInfile=false&allowUrlInLocalInfile=false",
                dorisDatasourceProcessor.getJdbcUrl(dorisConnectionParam));
    }

    @Test
    public void testGetDbType() {
        Assertions.assertEquals(DbType.DORIS, dorisDatasourceProcessor.getDbType());
    }

    @Test
    public void testGetValidationQuery() {
        Assertions.assertEquals(DataSourceConstants.MYSQL_VALIDATION_QUERY,
                dorisDatasourceProcessor.getValidationQuery());
    }

    @Test
    public void testGetDatasourceUniqueId() {
        DorisConnectionParam dorisConnectionParam = new DorisConnectionParam();
        dorisConnectionParam.setJdbcUrl("jdbc:mysql://localhost:3306/default");
        dorisConnectionParam.setUser("root");
        dorisConnectionParam.setPassword("123456");
        try (MockedStatic<PasswordUtils> mockedPasswordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            Mockito.when(PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("123456");
            Assertions.assertEquals("doris@root@123456@jdbc:mysql://localhost:3306/default",
                    dorisDatasourceProcessor.getDatasourceUniqueId(dorisConnectionParam, DbType.DORIS));
        }
    }

    @Test
    public void splitAndRemoveComment() {
        String sql =
                "set enable_unique_key_partial_update = true;\r\n\r\n" +
                        "insert into demo.table\r\n(age,name)\r\nselect 1, 'tom';\r\n\r\n" +
                        "set enable_unique_key_partial_update = false;\r\n\r\n\r\n";
        List<String> sqls = dorisDatasourceProcessor.splitAndRemoveComment(sql);
        Assertions.assertEquals(3, sqls.size());
        Assertions.assertEquals("set enable_unique_key_partial_update = true", sqls.get(0));
        Assertions.assertEquals("insert into demo.table\r\n(age,name)\r\nselect 1, 'tom'", sqls.get(1));
        Assertions.assertEquals("set enable_unique_key_partial_update = false", sqls.get(2));
    }

    @Test
    void testSplitAndRemoveCommentWithComments() {
        String sql = "-- This is a comment\r\n" +
                "select *, udfTest(p1) from table1 -- This is a comment\r\n;" +
                "/*Annotation test*/select * from table2/*Annotation test*/";
        List<String> result = dorisDatasourceProcessor.splitAndRemoveComment(sql);
        Assertions.assertEquals(2, result.size());
        Assertions.assertEquals("select *, udfTest(p1) from table1", result.get(0));
        Assertions.assertEquals("select * from table2", result.get(1));
    }

}
