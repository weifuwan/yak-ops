package io.yak.ops.datasource2.connector;

import io.yak.ops.datasource2.credential.CredentialManager;
import io.yak.ops.datasource2.session.DataSourceSession;

/** Runtime contract for a single configured source. */
public interface DataSourceOperations extends AutoCloseable {

    void initialize(DataSourceInfo info, CredentialManager credentials);

    void testConnection();

    default void validateOnCreate() {
        testConnection();
    }

    default <S extends DataSourceSession> S openSession(Class<S> sessionType) {
        return openSession(sessionType, () -> {
        });
    }

    /** A successful open transfers the release action to the session. */
    <S extends DataSourceSession> S openSession(Class<S> sessionType, Runnable release);

    @Override
    void close();
}
