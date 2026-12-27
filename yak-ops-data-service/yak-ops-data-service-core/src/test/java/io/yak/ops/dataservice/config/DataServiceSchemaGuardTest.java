package io.yak.ops.dataservice.config;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

class DataServiceSchemaGuardTest {

    @Test
    void addsMissingIncrementalColumnsAndRunsIdempotently() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:data-service-schema-guard;MODE=MySQL;"
                + "DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;");
        try (
                Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE t_yak_ops_data_service_call_log ("
                    + "id BIGINT PRIMARY KEY, project_code BIGINT NOT NULL)");
        }

        DataServiceSchemaGuard guard = new DataServiceSchemaGuard(dataSource, true);
        guard.afterPropertiesSet();
        guard.afterPropertiesSet();

        try (
                Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(
                        "SELECT request_id, http_status, error_code, consumer_id, client_ip "
                                + "FROM t_yak_ops_data_service_call_log")) {
            assertFalse(resultSet.next());
        }
    }
}
