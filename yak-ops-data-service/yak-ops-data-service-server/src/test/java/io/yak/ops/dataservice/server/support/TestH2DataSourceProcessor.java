package io.yak.ops.dataservice.server.support;

import io.yak.ops.common.utils.JSONUtils;
import io.yak.ops.plugin.datasource.api.datasource.AbstractDataSourceProcessor;
import io.yak.ops.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import io.yak.ops.plugin.datasource.api.utils.PasswordUtils;
import io.yak.ops.spi.datasource.BaseConnectionParam;
import io.yak.ops.spi.datasource.ConnectionParam;
import io.yak.ops.spi.enums.DbType;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Test-only datasource processor that lets the server E2E test query a real H2 database. */
public class TestH2DataSourceProcessor extends AbstractDataSourceProcessor {

    @Override
    public BaseDataSourceParamDTO castDatasourceParamDTO(String paramJson) {
        return JSONUtils.parseObject(paramJson, TestH2DataSourceParamDTO.class);
    }

    @Override
    public BaseDataSourceParamDTO createDatasourceParamDTO(String connectionJson) {
        TestH2ConnectionParam connectionParam = (TestH2ConnectionParam) createConnectionParams(connectionJson);
        TestH2DataSourceParamDTO paramDTO = new TestH2DataSourceParamDTO();
        paramDTO.setUserName(connectionParam.getUser());
        paramDTO.setDatabase(connectionParam.getDatabase());
        paramDTO.setOther(connectionParam.getOther());
        return paramDTO;
    }

    @Override
    public BaseConnectionParam createConnectionParams(BaseDataSourceParamDTO dataSourceParam) {
        TestH2DataSourceParamDTO paramDTO = (TestH2DataSourceParamDTO) dataSourceParam;
        TestH2ConnectionParam connectionParam = new TestH2ConnectionParam();
        connectionParam.setJdbcUrl("jdbc:h2:mem:" + paramDTO.getDatabase()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;");
        connectionParam.setDatabase(paramDTO.getDatabase());
        connectionParam.setUser(paramDTO.getUserName());
        connectionParam.setPassword(PasswordUtils.encodePassword(paramDTO.getPassword()));
        connectionParam.setDriverClassName(getDatasourceDriver());
        connectionParam.setValidationQuery(getValidationQuery());
        return connectionParam;
    }

    @Override
    public ConnectionParam createConnectionParams(String connectionJson) {
        return JSONUtils.parseObject(connectionJson, TestH2ConnectionParam.class);
    }

    @Override
    public String getDatasourceDriver() {
        return "org.h2.Driver";
    }

    @Override
    public String getValidationQuery() {
        return "select 1";
    }

    @Override
    public String getJdbcUrl(ConnectionParam connectionParam) {
        return ((TestH2ConnectionParam) connectionParam).getJdbcUrl();
    }

    @Override
    public Connection getConnection(ConnectionParam connectionParam) throws SQLException {
        TestH2ConnectionParam h2ConnectionParam = (TestH2ConnectionParam) connectionParam;
        return DriverManager.getConnection(getJdbcUrl(h2ConnectionParam), h2ConnectionParam.getUser(),
                PasswordUtils.decodePassword(h2ConnectionParam.getPassword()));
    }

    @Override
    public DbType getDbType() {
        return DbType.H2;
    }

    @Override
    public TestH2DataSourceProcessor create() {
        return new TestH2DataSourceProcessor();
    }

    public static class TestH2ConnectionParam extends BaseConnectionParam {
    }

    public static class TestH2DataSourceParamDTO extends BaseDataSourceParamDTO {

        @Override
        public DbType getType() {
            return DbType.H2;
        }
    }
}
