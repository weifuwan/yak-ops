package io.yak.ops.metadata.rel;

import io.yak.ops.metadata.NameIdentifier;

import java.util.List;

public interface SupportsPartitions {

    List<String> listPartitionNames(NameIdentifier table);
}
