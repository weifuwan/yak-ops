package io.yak.ops.meta.api.rel;

import lombok.Value;

@Value
public class Partition {

    String name;
    String method;
    String key;
    String boundary;
    String distributionKey;
    Integer buckets;
}
