package io.yak.ops.datasource2.session;

/** One operation's state, released independently of other sessions on the same source. */
public interface DataSourceSession extends AutoCloseable {

    @Override
    void close();
}
