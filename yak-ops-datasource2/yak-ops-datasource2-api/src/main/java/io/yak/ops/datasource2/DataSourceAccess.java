package io.yak.ops.datasource2;

import io.yak.ops.datasource2.session.DataSourceSession;

/** Bound to the caller's permissions. Opening a session transfers ownership to the caller. */
public interface DataSourceAccess {

    DataSource loadDataSource(long projectCode, long dataSourceId);

    <S extends DataSourceSession> S openSession(long projectCode, long dataSourceId, Class<S> sessionType);
}
