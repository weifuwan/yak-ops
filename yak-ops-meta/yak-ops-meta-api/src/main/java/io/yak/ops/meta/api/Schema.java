package io.yak.ops.meta.api;

import lombok.Value;

@Value
public class Schema {

    NameIdentifier identifier;
    String characterSet;
    String collation;
}
