package org.apache.flink.cdc.composer.utils;

import org.apache.flink.cdc.common.factories.Factory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.stream.Stream;

/**
 * Discovers connector factories from isolated plugin directories.
 *
 * <p>Each immediate directory containing JARs is treated as one plugin. Its JARs share one
 * child-first class loader, while sibling plugins receive independent class loaders.
 */
final class ConnectorPluginManager {

    static final String PLUGIN_DIRECTORY_PROPERTY = "yak.ops.plugins.directory";
    static final String PLUGIN_DIRECTORY_ENV = "YAK_OPS_PLUGIN_DIR";

    private static final Logger LOG = LoggerFactory.getLogger(ConnectorPluginManager.class);

    private final Path pluginDirectory;
    private final ClassLoader parentClassLoader;

    private volatile List<PluginFactory> pluginFactories;
    private volatile List<ConnectorPluginClassLoader> pluginClassLoaders;
    private volatile List<String> pluginLoadErrors;

    private ConnectorPluginManager() {
        this(resolvePluginDirectory(), Factory.class.getClassLoader());
    }

    ConnectorPluginManager(Path pluginDirectory, ClassLoader parentClassLoader) {
        this.pluginDirectory = pluginDirectory.toAbsolutePath().normalize();
        this.parentClassLoader = parentClassLoader;
    }

    static ConnectorPluginManager getInstance() {
        return Holder.INSTANCE;
    }

    <T extends Factory> T getFactoryByIdentifier(String identifier, Class<T> factoryClass) {
        List<PluginFactory> matches =
                getPluginFactories().stream()
                        .filter(registration -> matches(
                                registration.factory(), identifier, factoryClass))
                        .toList();

        if (matches.isEmpty()) {
            ClassLoader contextClassLoader = Thread.currentThread().getContextClassLoader();
            if (contextClassLoader instanceof ConnectorPluginClassLoader) {
                contextClassLoader = parentClassLoader;
            }
            matches = discoverFromClassPath(identifier, factoryClass, contextClassLoader);
        }

        if (matches.isEmpty()) {
            throw new IllegalStateException(
                    String.format(
                            "Cannot find factory with identifier '%s' and type '%s'. "
                                    + "Searched plugin directory '%s' and the application classpath. "
                                    + "Available factories: %s. Plugin load errors: %s",
                            identifier,
                            factoryClass.getName(),
                            pluginDirectory,
                            availableFactories(),
                            getPluginLoadErrors()));
        }

        if (matches.size() > 1) {
            throw new IllegalStateException(
                    String.format(
                            "Multiple factories found for identifier '%s' and type '%s': %s",
                            identifier,
                            factoryClass.getName(),
                            matches.stream()
                                    .map(registration ->
                                            registration.factory().getClass().getName()
                                                    + " ["
                                                    + registration.origin()
                                                    + "]")
                                    .sorted()
                                    .toList()));
        }

        return factoryClass.cast(matches.get(0).factory());
    }

    List<URL> getPluginJars(ClassLoader classLoader) {
        if (classLoader instanceof ConnectorPluginClassLoader pluginClassLoader) {
            return pluginClassLoader.getPluginJars();
        }
        return List.of();
    }

    private List<PluginFactory> discoverFromClassPath(
            String identifier, Class<?> factoryClass, ClassLoader classLoader) {
        ClassLoader discoveryClassLoader =
                classLoader == null ? parentClassLoader : classLoader;
        if (discoveryClassLoader == null) {
            return List.of();
        }

        List<PluginFactory> matches = new ArrayList<>();
        try {
            return FactoryDiscoveryUtils.withContextClassLoader(
                    discoveryClassLoader,
                    () -> {
                        ServiceLoader<Factory> loader =
                                ServiceLoader.load(Factory.class, discoveryClassLoader);
                        for (Factory factory : loader) {
                            if (factory != null && matches(factory, identifier, factoryClass)) {
                                matches.add(
                                        new PluginFactory(factory, "application classpath"));
                            }
                        }
                        return matches;
                    });
        } catch (ServiceConfigurationError error) {
            throw new IllegalStateException(
                    "Failed to discover factories from the application classpath", error);
        }
    }

    private List<PluginFactory> getPluginFactories() {
        List<PluginFactory> current = pluginFactories;
        if (current != null) {
            return current;
        }

        synchronized (this) {
            if (pluginFactories != null) {
                return pluginFactories;
            }

            List<PluginFactory> discovered = new ArrayList<>();
            List<ConnectorPluginClassLoader> classLoaders = new ArrayList<>();
            List<String> loadErrors = new ArrayList<>();
            if (!Files.isDirectory(pluginDirectory)) {
                LOG.debug(
                        "Connector plugin directory does not exist; classpath discovery remains available: {}",
                        pluginDirectory);
                pluginClassLoaders = List.of();
                pluginFactories = List.of();
                pluginLoadErrors = List.of();
                return pluginFactories;
            }

            try {
                for (Path directory : findPluginDirectories()) {
                    List<URL> pluginJars = findPluginJars(directory);
                    if (pluginJars.isEmpty()) {
                        continue;
                    }

                    ConnectorPluginClassLoader classLoader =
                            new ConnectorPluginClassLoader(pluginJars, parentClassLoader);
                    classLoaders.add(classLoader);

                    int registrationStart = discovered.size();
                    try {
                        FactoryDiscoveryUtils.withContextClassLoader(
                                classLoader,
                                () -> {
                                    ServiceLoader<Factory> serviceLoader =
                                            ServiceLoader.load(Factory.class, classLoader);
                                    for (Factory factory : serviceLoader) {
                                        if (factory != null) {
                                            String identifier = factory.identifier();
                                            discovered.add(
                                                    new PluginFactory(factory, directory.toString()));
                                            LOG.info(
                                                    "Loaded connector factory '{}' from plugin directory {}",
                                                    identifier,
                                                    directory);
                                        }
                                    }
                                    return null;
                                });
                    } catch (ServiceConfigurationError | LinkageError | RuntimeException error) {
                        // A broken optional plugin must not prevent healthy sibling plugins from
                        // being used. Do not keep a partially discovered plugin registered.
                        discovered.subList(registrationStart, discovered.size()).clear();
                        classLoaders.remove(classLoader);
                        close(List.of(classLoader));
                        loadErrors.add(directory + ": " + error.getMessage());
                        LOG.error("Skipping connector plugin directory {}", directory, error);
                        continue;
                    }

                    int factoryCount = discovered.size() - registrationStart;
                    if (factoryCount == 0) {
                        LOG.debug(
                                "No Factory service declarations found in plugin directory {}",
                                directory);
                    }
                }
            } catch (IOException exception) {
                close(classLoaders);
                throw new IllegalStateException(
                        "Failed to scan connector plugin directory " + pluginDirectory,
                        exception);
            } catch (RuntimeException exception) {
                close(classLoaders);
                throw exception;
            }

            pluginClassLoaders = List.copyOf(classLoaders);
            pluginFactories = List.copyOf(discovered);
            pluginLoadErrors = List.copyOf(loadErrors);
            LOG.info(
                    "Connector plugin discovery completed: {} plugin directories, {} factories",
                    pluginClassLoaders.size(),
                    pluginFactories.size());
            return pluginFactories;
        }
    }

    private List<Path> findPluginDirectories() throws IOException {
        try (Stream<Path> paths = Files.walk(pluginDirectory)) {
            return paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .map(Path::getParent)
                    .distinct()
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        }
    }

    private List<URL> findPluginJars(Path directory) throws IOException {
        try (Stream<Path> paths = Files.list(directory)) {
            return paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .sorted(Comparator.comparing(Path::toString))
                    .map(path -> {
                        try {
                            return path.toUri().toURL();
                        } catch (Exception exception) {
                            throw new IllegalStateException(
                                    "Unable to convert plugin JAR to URL: " + path, exception);
                        }
                    })
                    .toList();
        }
    }

    private List<String> getPluginLoadErrors() {
        List<String> errors = pluginLoadErrors;
        return errors == null ? List.of() : errors;
    }

    private List<String> availableFactories() {
        return getPluginFactories().stream()
                .map(registration ->
                        registration.factory().identifier()
                                + " -> "
                                + registration.factory().getClass().getName())
                .distinct()
                .sorted()
                .toList();
    }

    private boolean matches(Factory factory, String identifier, Class<?> factoryClass) {
        return identifier.equals(factory.identifier())
                && factoryClass.isAssignableFrom(factory.getClass());
    }

    private static Path resolvePluginDirectory() {
        String configured = System.getProperty(PLUGIN_DIRECTORY_PROPERTY);
        if (configured == null || configured.isBlank()) {
            configured = System.getenv(PLUGIN_DIRECTORY_ENV);
        }
        if (configured == null || configured.isBlank()) {
            configured = Paths.get(System.getProperty("user.dir"), "plugins").toString();
        }
        return Paths.get(configured);
    }

    private void closePluginClassLoaders() {
        List<ConnectorPluginClassLoader> classLoaders = pluginClassLoaders;
        if (classLoaders != null) {
            close(classLoaders);
        }
    }

    private static void close(List<ConnectorPluginClassLoader> classLoaders) {
        for (ConnectorPluginClassLoader classLoader : classLoaders) {
            try {
                classLoader.close();
            } catch (IOException exception) {
                LOG.warn("Failed to close connector plugin class loader", exception);
            }
        }
    }

    private static final class PluginFactory {

        private final Factory factory;
        private final String origin;

        private PluginFactory(Factory factory, String origin) {
            this.factory = factory;
            this.origin = origin;
        }

        private Factory factory() {
            return factory;
        }

        private String origin() {
            return origin;
        }
    }

    private static final class Holder {
        private static final ConnectorPluginManager INSTANCE = new ConnectorPluginManager();

        static {
            Runtime.getRuntime()
                    .addShutdownHook(
                            new Thread(
                                    INSTANCE::closePluginClassLoaders,
                                    "yak-ops-plugin-classloader-shutdown"));
        }
    }
}
