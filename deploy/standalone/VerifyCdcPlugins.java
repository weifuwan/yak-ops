import org.apache.flink.api.common.functions.MapFunction;
import org.apache.flink.api.common.restartstrategy.RestartStrategies;
import org.apache.flink.cdc.common.factories.DataSinkFactory;
import org.apache.flink.cdc.common.factories.DataSourceFactory;
import org.apache.flink.cdc.common.factories.Factory;
import org.apache.flink.cdc.composer.flink.FlinkEnvironmentUtils;
import org.apache.flink.cdc.composer.flink.FlinkPipelineExecution;
import org.apache.flink.cdc.composer.utils.ConnectorClassLoadingPolicy;
import org.apache.flink.cdc.composer.utils.FactoryDiscoveryUtils;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.RestOptions;
import org.apache.flink.runtime.jobgraph.JobGraph;
import org.apache.flink.runtime.minicluster.MiniCluster;
import org.apache.flink.runtime.minicluster.MiniClusterConfiguration;
import org.apache.flink.shaded.asm9.org.objectweb.asm.ClassReader;
import org.apache.flink.shaded.asm9.org.objectweb.asm.ClassWriter;
import org.apache.flink.shaded.asm9.org.objectweb.asm.commons.ClassRemapper;
import org.apache.flink.shaded.asm9.org.objectweb.asm.commons.Remapper;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

/** Verify the assembled distribution with only its libs on the application classpath. */
public final class VerifyCdcPlugins {
    private static final String CONNECTORS = "org/apache/flink/cdc/connectors/";
    private static final String INDEX = "META-INF/yak-ops/debezium-classes";

    public static void main(String[] args) throws Exception {
        rejectHostLeaks();
        List<DataSourceFactory> sources = List.of("mysql", "oceanbase", "postgres", "jdbc").stream()
                .map(id -> FactoryDiscoveryUtils.getFactoryByIdentifier(id, DataSourceFactory.class))
                .toList();
        List<DataSinkFactory> sinks = List.of("jdbc", "doris").stream()
                .map(id -> FactoryDiscoveryUtils.getFactoryByIdentifier(id, DataSinkFactory.class))
                .toList();
        Map<String, Map<String, byte[]>> plugins = new HashMap<>();
        Set<Path> verified = new LinkedHashSet<>();
        for (Factory source : sources) {
            for (Factory sink : sinks) {
                Map<String, byte[]> combined = new HashMap<>();
                for (Factory factory : List.of(source, sink)) {
                    List<URL> urls = FactoryDiscoveryUtils.getJarPathsByIdentifier(factory);
                    if (urls.isEmpty()) {
                        throw new IllegalStateException("Missing plugin JARs for " + factory);
                    }
                    Path directory = Path.of(urls.get(0).toURI()).getParent();
                    Map<String, byte[]> group = new HashMap<>();
                    for (URL url : urls) {
                        String key = url.toExternalForm();
                        if (!plugins.containsKey(key)) {
                            plugins.put(key, inspect(Path.of(url.toURI())));
                        }
                        group.putAll(plugins.get(key));
                        plugins.get(key).forEach((name, bytes) -> {
                            byte[] previous = combined.putIfAbsent(name, bytes);
                            if (previous != null && !Arrays.equals(previous, bytes)) {
                                throw new IllegalStateException("Conflicting " + name + " for "
                                        + source.identifier() + " -> " + sink.identifier() + " in " + key);
                            }
                        });
                    }
                    if (verified.add(directory)) {
                        verifyReferences(directory, group);
                    }
                }
            }
        }
        if (args.length > 0 && args[0].equals("--smoke")) {
            smoke(sources, sinks.get(0));
        }
    }

    private static void rejectHostLeaks() throws IOException {
        for (String entry : System.getProperty("java.class.path").split(java.io.File.pathSeparator)) {
            if (!entry.endsWith(".jar")) {
                continue;
            }
            try (JarFile jar = new JarFile(entry)) {
                var leak = jar.stream().map(item -> item.getName())
                        .filter(name -> name.endsWith(".class") && (name.startsWith("io/debezium/")
                                || name.startsWith("com/github/shyiko/mysql/binlog/")
                                || name.startsWith(CONNECTORS)))
                        .findFirst();
                if (leak.isPresent()) {
                    throw new IllegalStateException("Plugin class " + leak.get() + " leaked into " + entry);
                }
            }
        }
    }

    private static Map<String, byte[]> inspect(Path path) throws IOException {
        Map<String, byte[]> classes = new HashMap<>();
        try (JarFile jar = new JarFile(path.toFile())) {
            for (var entry : jar.stream().toList()) {
                String name = entry.getName();
                if (!name.endsWith(".class") || name.endsWith("module-info.class")) {
                    continue;
                }
                try (var stream = jar.getInputStream(entry)) {
                    if (classes.put(name, stream.readAllBytes()) != null) {
                        throw new IllegalStateException("Duplicate " + name + " in " + path);
                    }
                }
            }
            if (classes.containsKey("io/debezium/connector/mysql/MySqlConnection.class")
                    || classes.containsKey("io/debezium/connector/postgresql/PostgresConnector.class")) {
                var index = jar.getJarEntry(INDEX);
                if (index == null) {
                    throw new IllegalStateException("Missing class ownership index in " + path);
                }
                try (var stream = jar.getInputStream(index)) {
                    String manifest = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    for (String line : manifest.lines().toList()) {
                        if (!classes.containsKey(line.split(" ", 2)[0])) {
                            throw new IllegalStateException("Missing indexed class " + line + " in " + path);
                        }
                    }
                }
            }
        }
        System.out.println("Verified " + classes.size() + " classes in " + path.getFileName());
        return classes;
    }

    // Check direct references, including method descriptors and instructions, in the CDC reader
    // and Debezium. Optional third-party integrations outside these namespaces are not required.
    private static void verifyReferences(Path jar, Map<String, byte[]> classes) {
        Map<String, String> missing = new TreeMap<>();
        classes.forEach((owner, bytes) -> {
            if (!owner.startsWith("io/debezium/") && !owner.startsWith("com/github/shyiko/")
                    && !(owner.startsWith(CONNECTORS) && !owner.startsWith(CONNECTORS + "shaded/"))) {
                return;
            }
            Remapper references = new Remapper() {
                @Override
                public String map(String type) {
                    if ((type.startsWith("io/debezium/") || type.startsWith("com/github/shyiko/")
                            || type.startsWith(CONNECTORS)) && !classes.containsKey(type + ".class")) {
                        missing.putIfAbsent(type, owner);
                    }
                    return type;
                }
            };
            new ClassReader(bytes).accept(new ClassRemapper(new ClassWriter(0), references),
                    ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        });
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Unresolved classes and their callers in " + jar + " " + missing);
        }
    }

    private static void smoke(List<DataSourceFactory> sources, DataSinkFactory jdbc) throws Exception {
        Configuration config = new Configuration();
        ConnectorClassLoadingPolicy.configure(config);
        config.set(RestOptions.ADDRESS, "127.0.0.1");
        config.set(RestOptions.BIND_ADDRESS, "127.0.0.1");
        MiniClusterConfiguration clusterConfig = new MiniClusterConfiguration.Builder()
                .setConfiguration(config).setNumTaskManagers(1).setNumSlotsPerTaskManager(1)
                .withRandomPorts().build();
        try (MiniCluster cluster = new MiniCluster(clusterConfig)) {
            cluster.start();
            for (DataSourceFactory source : sources) {
                try (StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment(config)) {
                    env.setParallelism(1);
                    env.setRestartStrategy(RestartStrategies.noRestart());
                    Set<String> expected = new LinkedHashSet<>();
                    for (Factory factory : List.of(source, jdbc)) {
                        FlinkEnvironmentUtils.addPluginJars(env, factory);
                        FactoryDiscoveryUtils.getJarPathsByIdentifier(factory).stream()
                                .map(URL::toExternalForm).forEach(expected::add);
                    }
                    env.fromData(source.identifier()).map(new Probe(source.getClass().getName())).print();
                    JobGraph graph = new FlinkPipelineExecution(env, "verify-" + source.identifier(), true)
                            .getJobGraph();
                    if (graph.getUserJars().size() != expected.size()) {
                        throw new IllegalStateException("Unexpected job dependencies " + graph.getUserJars());
                    }
                    cluster.submitJob(graph).get(30, TimeUnit.SECONDS);
                    cluster.requestJobResult(graph.getJobID()).get(60, TimeUnit.SECONDS)
                            .toJobExecutionResult(VerifyCdcPlugins.class.getClassLoader());
                }
            }
        }
    }

    /** Runs inside a real Flink task, with the JobGraph's user-code loader. */
    public static final class Probe implements MapFunction<String, String> {
        private final String factory;

        Probe(String factory) {
            this.factory = factory;
        }

        @Override
        public String map(String source) throws Exception {
            ClassLoader loader = Thread.currentThread().getContextClassLoader();
            if (loader.loadClass(Factory.class.getName()) != Factory.class) {
                throw new IllegalStateException("Duplicate CDC SPI");
            }
            DataSourceFactory reader = (DataSourceFactory) loader
                    .loadClass(factory).getConstructor().newInstance();
            if (!source.equals(reader.identifier())) {
                throw new IllegalStateException("Unexpected source implementation " + reader);
            }
            resolve(loader, "org.apache.flink.cdc.connectors.jdbc.factory.JdbcDataSinkFactory");
            resolve(loader, "org.apache.flink.cdc.connectors.jdbc.factory.JdbcDataSourceFactory");
            if (source.equals("postgres")) {
                resolve(loader, "org.apache.flink.cdc.connectors.postgres.source.fetch.PostgresScanFetchTask");
                resolve(loader, "org.apache.flink.cdc.connectors.postgres.source.fetch.PostgresStreamFetchTask");
                resolve(loader, "io.debezium.connector.postgresql.connection.PostgresConnection");
                loader.loadClass("io.debezium.connector.postgresql.connection.Lsn")
                        .getMethod("isNonStopping");
            }
            if (source.equals("oceanbase")) {
                resolve(loader, "org.apache.flink.cdc.connectors.oceanbase.factory.OceanBaseDataSourceFactory");
            }
            if (source.equals("mysql") || source.equals("oceanbase")) {
                String prefix = "org.apache.flink.cdc.connectors.mysql.debezium.";
                resolve(loader, prefix + "task.context.StatefulTaskContext");
                resolve(loader, prefix + "reader.SnapshotSplitReader");
                resolve(loader, prefix + "reader.BinlogSplitReader");
                for (String phase : List.of("Snapshot", "Streaming")) {
                    String metrics = "io.debezium.connector.mysql.MySql" + phase + "ChangeEventSourceMetrics";
                    resolve(loader, metrics);
                    resolve(loader, metrics + "MXBean");
                }
            }
            return "MiniCluster verified " + source + " -> jdbc";
        }

        private static void resolve(ClassLoader loader, String name) throws Exception {
            Class<?> type = Class.forName(name, false, loader);
            if (type.getClassLoader() == Factory.class.getClassLoader()) {
                throw new IllegalStateException("Plugin leaked to application classpath: " + name);
            }
            type.getDeclaredConstructors();
            type.getDeclaredMethods();
            System.out.println(name + " loader=" + type.getClassLoader()
                    + " source=" + type.getProtectionDomain().getCodeSource().getLocation());
        }
    }
}
