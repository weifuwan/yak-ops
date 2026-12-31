package io.yak.ops.datasource2.jdbc;

import io.yak.ops.datasource2.connector.BasePropertiesMetadata;
import io.yak.ops.datasource2.connector.PropertyEntry;

public class JdbcDataSourcePropertiesMetadata extends BasePropertiesMetadata {

    public static final String HOST = "host";
    public static final String PORT = "port";
    public static final String DATABASE = "database";
    public static final String USERNAME = "username";
    public static final String PASSWORD = "password";
    public static final String MIN_SIZE = "jdbc.pool.min-size";
    public static final String MAX_SIZE = "jdbc.pool.max-size";
    public static final String MAX_IDLE = "jdbc.pool.max-idle";
    public static final String MAX_WAIT = "jdbc.pool.max-wait-ms";
    public static final String TEST_ON_BORROW = "jdbc.pool.test-on-borrow";
    public static final String CONNECT_TIMEOUT = "jdbc.pool.connect-timeout-ms";
    public static final String SOCKET_TIMEOUT = "jdbc.socket-timeout-ms";
    public static final String VERIFY_ON_CREATE = "verify-on-create";

    public JdbcDataSourcePropertiesMetadata(JdbcDataSourceCapability jdbc) {
        super(new PropertyEntry(HOST, true, false),
                new PropertyEntry(PORT, true, false),
                new PropertyEntry(DATABASE, jdbc.requiresDatabase(), false),
                new PropertyEntry(USERNAME, true, false),
                new PropertyEntry(PASSWORD, false, true),
                new PropertyEntry(MIN_SIZE, "0"),
                new PropertyEntry(MAX_SIZE, "10"),
                new PropertyEntry(MAX_IDLE, "8"),
                new PropertyEntry(MAX_WAIT, "30000"),
                new PropertyEntry(TEST_ON_BORROW, "true"),
                new PropertyEntry(CONNECT_TIMEOUT, "30000"),
                new PropertyEntry(SOCKET_TIMEOUT, "0"),
                new PropertyEntry(VERIFY_ON_CREATE, "true"));
    }
}
