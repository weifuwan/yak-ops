package io.yak.ops.datasource2.core.connector;

import io.yak.ops.datasource2.api.DataSourceProvider;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 每个外部插件目录独立加载插件及驱动，宿主与插件共享 SPI 和元数据契约。 */
final class PluginClassLoader extends URLClassLoader {

    private static final String SPI = "META-INF/services/" + DataSourceProvider.class.getName();

    private PluginClassLoader(URL[] urls) {
        super(urls, DataSourceProvider.class.getClassLoader());
    }

    static PluginClassLoader open(Path root, String provider) {
        if (provider == null || !provider.matches("[A-Za-z0-9][A-Za-z0-9_-]*")) {
            throw new IllegalArgumentException("数据源插件标识非法");
        }
        if (root == null) {
            return null;
        }
        Path directory = root.resolve(provider.toLowerCase(Locale.ROOT));
        if (Files.notExists(directory)) {
            return null;
        }
        try (Stream<Path> files = Files.list(directory)) {
            Path base = root.toRealPath();
            List<Path> jars = files.filter(file -> file.toString().endsWith(".jar"))
                    .sorted().collect(Collectors.toList());
            if (jars.isEmpty()) {
                throw new IllegalStateException("外部插件目录没有 JAR 文件");
            }
            URL[] urls = new URL[jars.size()];
            for (int i = 0; i < urls.length; i++) {
                Path jar = jars.get(i).toRealPath();
                if (!jar.startsWith(base) || !Files.isRegularFile(jar)) {
                    throw new IllegalArgumentException("非法插件路径");
                }
                urls[i] = jar.toUri().toURL();
            }
            return new PluginClassLoader(urls);
        } catch (IOException e) {
            throw new UncheckedIOException("读取插件目录失败", e);
        }
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.")
                || name.startsWith("io.yak.ops.datasource2.api.") || name.startsWith("io.yak.ops.datasource2.core.")
                || name.startsWith("io.yak.ops.meta.api.") || name.startsWith("org.slf4j.")) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> type = findLoadedClass(name);
            if (type == null) {
                try {
                    type = findClass(name);
                } catch (ClassNotFoundException missing) {
                    if (name.startsWith("com.mysql.cj.") || name.startsWith("io.yak.ops.datasource2.provider.mysql.")
                            || name.startsWith("io.yak.ops.datasource2.provider.doris.")) {
                        throw missing;
                    }
                    type = super.loadClass(name, false);
                }
            }
            if (resolve) {
                resolveClass(type);
            }
            return type;
        }
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        return SPI.equals(name) ? findResources(name) : super.getResources(name);
    }

    static <T> T call(PluginClassLoader loader, Supplier<T> work) {
        if (loader == null) {
            return work.get();
        }
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);
        try {
            return work.get();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    @Override
    public void close() {
        try {
            super.close();
        } catch (IOException e) {
            throw new UncheckedIOException("释放插件失败", e);
        }
    }
}
