import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.regex.Pattern;

/** Runs before Shade. Local source JARs supply their own classes, including nested classes. */
final class PrepareDebezium {
    private static final Set<String> SHARED = Set.of(
            "io/debezium/embedded/EmbeddedEngineChangeEvent",
            "io/debezium/relational/HistorizedRelationalDatabaseConnectorConfig",
            "io/debezium/relational/RelationalChangeRecordEmitter",
            "io/debezium/relational/RelationalTableFilters");

    private static final Set<String> MYSQL = Set.of(
            "io/debezium/connector/mysql/MySqlConnection",
            "io/debezium/connector/mysql/MySqlDefaultValueConverter",
            "io/debezium/connector/mysql/MySqlSnapshotChangeEventSource",
            "io/debezium/connector/mysql/MySqlStreamingChangeEventSource",
            "io/debezium/connector/mysql/MySqlValueConverters",
            "io/debezium/connector/mysql/antlr/listener/DefaultValueParserListener",
            "com/github/shyiko/mysql/binlog/event/deserialization/ColumnType",
            "com/github/shyiko/mysql/binlog/event/deserialization/TableMapEventDataDeserializer",
            "com/github/shyiko/mysql/binlog/event/deserialization/TableMapEventMetadataDeserializer",
            "com/github/shyiko/mysql/binlog/event/deserialization/json/JsonStringFormatter",
            "com/github/shyiko/mysql/binlog/io/BufferedSocketInputStream");

    private static final Set<String> POSTGRES = Set.of(
            "io/debezium/connector/postgresql/PostgresStreamingChangeEventSource",
            "io/debezium/connector/postgresql/connection/Lsn",
            "io/debezium/connector/postgresql/connection/PostgresConnection",
            "io/debezium/connector/postgresql/connection/PostgresReplicationConnection");

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args[0]);
        String upstreamVersion = "-" + args[1] + ".jar";
        String localVersion = "-" + args[2] + ".jar";
        Map<String, String> owners = new TreeMap<>();
        Map<String, byte[]> upstream = new TreeMap<>();
        Set<String> patches = new HashSet<>();
        for (String entry : args[3].split(Pattern.quote(File.pathSeparator))) {
            Path path = Path.of(entry);
            String name = path.getFileName().toString();
            boolean local = name.startsWith("yak-ops-connector-") && name.endsWith(localVersion);
            boolean debezium = name.startsWith("debezium-") && name.endsWith(upstreamVersion);
            if (!local && !debezium && !name.startsWith("mysql-binlog-connector-java-")) {
                continue;
            }
            try (JarFile jar = new JarFile(path.toFile())) {
                for (JarEntry item : jar.stream().toList()) {
                    String key = item.getName();
                    if (!key.endsWith(".class") || !(key.startsWith("io/debezium/")
                            || key.startsWith("com/github/shyiko/mysql/binlog/"))) {
                        continue;
                    }
                    String previous = owners.putIfAbsent(key, name);
                    if (local) {
                        if (!patches.add(key)) {
                            throw new IllegalStateException("Multiple CDC patches for " + key);
                        }
                        owners.put(key, name);
                    } else {
                        try (var stream = jar.getInputStream(item)) {
                            if (upstream.putIfAbsent(key, stream.readAllBytes()) != null) {
                                throw new IllegalStateException(
                                        "Duplicate Debezium class " + key + " in " + name + " and " + previous);
                            }
                        }
                    }
                }
            }
        }

        Set<String> expected = new HashSet<>(SHARED);
        if (patches.contains("io/debezium/connector/mysql/MySqlConnection.class")) {
            expected.addAll(MYSQL);
        } else {
            expected.addAll(POSTGRES);
        }
        Set<String> replaced = new HashSet<>();
        for (String key : patches) {
            if (upstream.remove(key) == null) {
                continue;
            }
            String type = key.substring(0, key.length() - ".class".length());
            int nested = type.indexOf('$');
            if (nested >= 0) {
                type = type.substring(0, nested);
            }
            if (!expected.contains(type)) {
                throw new IllegalStateException("Unreviewed Debezium override " + key + " from " + owners.get(key));
            }
            replaced.add(type);
        }
        Set<String> missing = new HashSet<>(expected);
        missing.removeAll(replaced);
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing Debezium or CDC override inputs " + missing);
        }
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(output))) {
            for (var entry : upstream.entrySet()) {
                write(jar, entry.getKey(), entry.getValue());
            }
            StringBuilder index = new StringBuilder();
            owners.forEach((key, owner) -> index.append(key).append(' ').append(owner).append('\n'));
            write(jar, "META-INF/yak-ops/debezium-classes", index.toString().getBytes(StandardCharsets.UTF_8));
        }
        System.out.println("Debezium class ownership: " + upstream.size() + " original, "
                + patches.size() + " CDC classes, overrides " + replaced);
    }

    private static void write(JarOutputStream jar, String key, byte[] bytes) throws IOException {
        JarEntry entry = new JarEntry(key);
        entry.setTime(0);
        jar.putNextEntry(entry);
        jar.write(bytes);
        jar.closeEntry();
    }
}
