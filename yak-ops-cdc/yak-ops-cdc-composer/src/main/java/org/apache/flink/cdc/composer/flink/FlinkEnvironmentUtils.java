package org.apache.flink.cdc.composer.flink;

import org.apache.flink.cdc.common.annotation.Internal;
import org.apache.flink.cdc.common.factories.Factory;
import org.apache.flink.cdc.composer.utils.FactoryDiscoveryUtils;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.PipelineOptions;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/** Registers job dependencies in discovery order, including sibling JARs of each factory. */
@Internal
public final class FlinkEnvironmentUtils {
    private static final Logger LOG = LoggerFactory.getLogger(FlinkEnvironmentUtils.class);

    private FlinkEnvironmentUtils() {}

    public static void addPluginJars(StreamExecutionEnvironment env, Factory factory) {
        Class<?> type = factory.getClass();
        List<URL> jars = FactoryDiscoveryUtils.getJarPathsByIdentifier(factory);
        LOG.debug(
                "Connector {} class={} loader={} source={} pluginJars={}",
                factory.identifier(),
                type.getName(),
                type.getClassLoader(),
                type.getProtectionDomain().getCodeSource(),
                jars);
        addJar(env, jars);
    }

    public static void addJar(StreamExecutionEnvironment env, URL jarUrl) {
        addJar(env, List.of(jarUrl));
    }

    public static void addJar(StreamExecutionEnvironment env, Collection<URL> jarUrls) {
        if (jarUrls.isEmpty()) {
            return;
        }
        LinkedHashSet<String> jars =
                new LinkedHashSet<>(
                        env.getConfiguration().getOptional(PipelineOptions.JARS).orElse(List.of()));
        jarUrls.stream().map(URL::toExternalForm).forEach(jars::add);
        Configuration dependencies = new Configuration();
        dependencies.set(PipelineOptions.JARS, List.copyOf(jars));
        env.configure(dependencies);
    }
}
