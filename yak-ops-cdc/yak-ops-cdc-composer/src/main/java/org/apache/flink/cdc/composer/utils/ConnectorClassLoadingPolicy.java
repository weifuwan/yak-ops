package org.apache.flink.cdc.composer.utils;

import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.CoreOptions;

import java.util.List;

/** Shared APIs must have one defining loader during discovery and in the TaskManager. */
public final class ConnectorClassLoadingPolicy {

    private static final List<String> PARENT_FIRST =
            List.of(
                    "java.",
                    "jdk.",
                    "sun.",
                    "io.yak.ops.",
                    "scala.",
                    "org.apache.flink.api.",
                    "org.apache.flink.annotation.",
                    "org.apache.flink.configuration.",
                    "org.apache.flink.connector.base.",
                    "org.apache.flink.core.",
                    "org.apache.flink.metrics.",
                    "org.apache.flink.runtime.",
                    "org.apache.flink.shaded.",
                    "org.apache.flink.streaming.",
                    "org.apache.flink.table.",
                    "org.apache.flink.types.",
                    "org.apache.flink.util.",
                    "org.apache.flink.cdc.common.",
                    "org.apache.flink.cdc.composer.",
                    "org.apache.flink.cdc.runtime.",
                    "com.esotericsoftware.kryo",
                    "org.apache.hadoop.",
                    "javax.annotation.",
                    "org.xml",
                    "javax.xml",
                    "org.apache.xerces",
                    "org.w3c",
                    "org.rocksdb.",
                    "org.slf4j",
                    "org.apache.log4j",
                    "org.apache.logging",
                    "org.apache.commons.logging",
                    "ch.qos.logback");

    private ConnectorClassLoadingPolicy() {}

    static boolean isParentFirst(String name) {
        for (String prefix : PARENT_FIRST) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public static void configure(Configuration configuration) {
        configuration.set(CoreOptions.CLASSLOADER_RESOLVE_ORDER, "child-first");
        configuration.set(CoreOptions.ALWAYS_PARENT_FIRST_LOADER_PATTERNS, PARENT_FIRST);
    }
}
