package io.yak.ops.datasource2.datasource;

/** The host checks the current principal's project permission and returns the audit actor. */
@FunctionalInterface
public interface DataSourceAuthorizer {

    enum Action {
        READ, TEST, CREATE, ALTER, DROP, OPEN_SESSION
    }

    String authorize(long projectCode, Action action);
}
