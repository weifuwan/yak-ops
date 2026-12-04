package org.apache.flink.cdc.composer.utils;

import org.apache.flink.cdc.common.factories.Factory;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Loads one connector plugin and its private dependencies without exposing them to sibling plugins.
 *
 * <p>Flink CDC SPI and runtime types are parent-loaded so connector implementations share the same
 * API types as the host application. Connector implementation and third-party packages remain
 * child-first.
 */
final class ConnectorPluginClassLoader extends URLClassLoader {

    private static final String FACTORY_SERVICE_RESOURCE =
            "META-INF/services/" + Factory.class.getName();

    private static final List<String> PARENT_FIRST_PREFIXES =
            List.of(
                    "java.",
                    "javax.annotation.",
                    "javax.xml.",
                    "jdk.",
                    "sun.",
                    "org.slf4j.",
                    "org.apache.logging.log4j.",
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
                    "org.apache.flink.cdc.runtime.");

    static {
        registerAsParallelCapable();
    }

    private final List<URL> pluginJars;

    ConnectorPluginClassLoader(List<URL> pluginJars, ClassLoader parent) {
        super(pluginJars.toArray(new URL[0]), parent);
        this.pluginJars = List.copyOf(pluginJars);
    }

    List<URL> getPluginJars() {
        return pluginJars;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                if (isParentFirst(name)) {
                    try {
                        loaded = loadFromParent(name);
                    } catch (ClassNotFoundException ignored) {
                        loaded = findClass(name);
                    }
                } else {
                    try {
                        loaded = findClass(name);
                    } catch (ClassNotFoundException ignored) {
                        loaded = loadFromParent(name);
                    }
                }
            }

            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    @Override
    public URL getResource(String name) {
        URL resource = findResource(name);
        if (resource != null) {
            return resource;
        }
        ClassLoader parent = getParent();
        return parent == null
                ? ClassLoader.getSystemResource(name)
                : parent.getResource(name);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        if (FACTORY_SERVICE_RESOURCE.equals(name)) {
            // A plugin must expose only its own Factory declarations. Parent service files belong
            // to other plugins and must not be mixed into this plugin's discovery scope.
            return findResources(name);
        }

        // Prefer plugin resources (including JDBC driver service declarations), then retain
        // access to shared application resources.
        List<URL> resources = new ArrayList<>();
        Enumeration<URL> pluginResources = findResources(name);
        while (pluginResources.hasMoreElements()) {
            resources.add(pluginResources.nextElement());
        }

        ClassLoader parent = getParent();
        Enumeration<URL> parentResources =
                parent == null ? ClassLoader.getSystemResources(name) : parent.getResources(name);
        while (parentResources.hasMoreElements()) {
            resources.add(parentResources.nextElement());
        }
        return Collections.enumeration(resources);
    }

    private Class<?> loadFromParent(String name) throws ClassNotFoundException {
        ClassLoader parent = getParent();
        return parent == null ? Class.forName(name, false, null) : parent.loadClass(name);
    }

    private boolean isParentFirst(String className) {
        for (String prefix : PARENT_FIRST_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
