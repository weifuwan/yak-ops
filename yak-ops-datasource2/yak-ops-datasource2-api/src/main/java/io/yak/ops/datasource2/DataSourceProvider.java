package io.yak.ops.datasource2;

/** Stateless plugin descriptor discovered by ServiceLoader. */
public interface DataSourceProvider {

    String shortName();
}
