package io.yak.ops.datasource2.utils;

import io.yak.ops.datasource2.DataSourceProvider;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Enumeration;

/** Share API classes with the host while discovering only providers packaged in this plugin. */
public final class IsolatedClassLoader extends URLClassLoader {

    private static final String PROVIDER_FILE = "META-INF/services/" + DataSourceProvider.class.getName();

    public IsolatedClassLoader(URL[] classpath, ClassLoader parent) {
        super(classpath, parent);
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        return PROVIDER_FILE.equals(name) ? findResources(name) : super.getResources(name);
    }
}
