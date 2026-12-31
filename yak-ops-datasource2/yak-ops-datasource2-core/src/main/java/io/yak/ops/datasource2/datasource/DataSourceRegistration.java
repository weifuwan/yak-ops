package io.yak.ops.datasource2.datasource;

import io.yak.ops.datasource2.Audit;
import io.yak.ops.datasource2.DataSource;
import io.yak.ops.datasource2.meta.AuditInfo;
import io.yak.ops.datasource2.meta.DataSourceEntity;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

/** Public identity and private connection settings must never share the same object. */
@Getter
@Accessors(fluent = true)
final class DataSourceRegistration implements DataSourceEntity {

    private final DataSource source;
    private final String description;
    private final Map<String, String> properties;
    private final Map<String, String> credentialReferences;

    DataSourceRegistration(DataSource source, String description, Map<String, String> properties,
                           Map<String, String> references) {
        this.source = source;
        this.description = description;
        this.properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
        this.credentialReferences = Collections.unmodifiableMap(new LinkedHashMap<>(references));
    }

    static DataSource create(long project, long id, String name, String provider, String actor) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Data source name is required");
        }
        Instant now = Instant.now();
        return new Identity(project, id, name.trim(), provider, true, 1, new AuditRecord(actor, now, actor, now));
    }

    static DataSource nextVersion(DataSource source, String actor) {
        Audit audit = source.auditInfo();
        return new Identity(source.projectCode(), source.id(), source.name(), source.provider(), source.enabled(),
                Math.incrementExact(source.version()),
                new AuditRecord(audit.creator(), audit.createdAt(), actor, Instant.now()));
    }

    @Getter
    @Accessors(fluent = true)
    @RequiredArgsConstructor
    private static final class Identity implements DataSource {

        private final long projectCode;
        private final long id;
        private final String name;
        private final String provider;
        private final boolean enabled;
        private final long version;
        private final AuditInfo auditInfo;
    }

    @Getter
    @Accessors(fluent = true)
    @RequiredArgsConstructor
    private static final class AuditRecord implements AuditInfo {

        private final String creator;
        private final Instant createdAt;
        private final String lastModifier;
        private final Instant updatedAt;
    }
}
