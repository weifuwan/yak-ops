package io.yak.ops.datasource2.jdbc;

import io.yak.ops.datasource2.session.SqlSession;

import java.sql.Connection;

/** JDBC handles stay in the provider layer. SQL consumers depend on SqlSession. */
public interface JdbcSession extends SqlSession {

    Connection connection();
}
