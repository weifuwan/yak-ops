package io.yak.ops.datasource2;

/** Public identity of a registered connection. Credentials belong to the provider. */
public interface DataSource extends Auditable {

    long id();

    long projectCode();

    String name();

    String provider();

    boolean enabled();

    long version();
}
