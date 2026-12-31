package io.yak.ops.metadata;

public interface MetadataObject {

    enum Type {
        CATALOG,
        DATABASE,
        SCHEMA,
        TABLE,
        VIEW,
        COLUMN,
        TOPIC,
        FILESET
    }

    Type type();

    NameIdentifier identifier();
}
