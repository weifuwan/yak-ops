package org.apache.flink.cdc.composer.utils;

import org.apache.flink.cdc.common.annotation.Internal;
import org.apache.flink.cdc.common.factories.Factory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Discovery utilities for {@link Factory}. */
@Internal
public class FactoryDiscoveryUtils {

    private static final Logger LOG = LoggerFactory.getLogger(FactoryDiscoveryUtils.class);

    private FactoryDiscoveryUtils() {}

    /** Returns the {@link Factory} for the given identifier. */
    @Nonnull
    public static <T extends Factory> T getFactoryByIdentifier(
            String identifier, Class<T> factoryClass) {
        return ConnectorPluginManager.getInstance()
                .getFactoryByIdentifier(identifier, factoryClass);
    }

    /**
     * Returns every JAR belonging to the plugin that provides the given factory.
     *
     * <p>For application-classpath factories, the containing JAR is returned when available. A
     * factory loaded from compiled classes has no distributable JAR and therefore returns an empty
     * list.
     */
    public static List<URL> getJarPathsByIdentifier(Factory factory) {
        List<URL> pluginJars =
                ConnectorPluginManager.getInstance()
                        .getPluginJars(factory.getClass().getClassLoader());
        if (!pluginJars.isEmpty()) {
            return pluginJars;
        }
        return getContainingJar(factory)
                .map(Collections::singletonList)
                .orElseGet(Collections::emptyList);
    }

    /**
     * Returns the first JAR belonging to the factory. Kept for callers that need a single artifact.
     */
    public static <T extends Factory> Optional<URL> getJarPathByIdentifier(T factory) {
        return getJarPathsByIdentifier(factory).stream().findFirst();
    }

    /**
     * Executes factory code with its defining class loader as the thread context class loader.
     * The previous context loader is always restored, including when factory creation fails.
     */
    public static <T> T withContextClassLoader(ClassLoader classLoader, Supplier<T> action) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        if (classLoader == null || classLoader == previous) {
            return action.get();
        }

        try {
            thread.setContextClassLoader(classLoader);
            return action.get();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private static Optional<URL> getContainingJar(Factory factory) {
        try {
            CodeSource codeSource =
                    factory.getClass().getProtectionDomain().getCodeSource();
            if (codeSource == null || codeSource.getLocation() == null) {
                return Optional.empty();
            }

            URL url = codeSource.getLocation();
            String urlString = url.toString();
            // The JAR is already available in Flink's user library directory.
            if (urlString.startsWith("local:///opt/flink/usrlib/")) {
                return Optional.empty();
            }
            if (Files.isDirectory(Paths.get(url.toURI()))) {
                LOG.debug(
                        "Factory class '{}' is loaded from a classes directory '{}'; no JAR will be added to the Flink job.",
                        factory.getClass().getName(),
                        url);
                return Optional.empty();
            }
            return Optional.of(url);
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Failed to locate JAR for factory '" + factory.identifier() + "'",
                    exception);
        }
    }
}
