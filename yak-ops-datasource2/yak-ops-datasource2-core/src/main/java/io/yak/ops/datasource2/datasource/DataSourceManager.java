package io.yak.ops.datasource2.datasource;

import io.yak.ops.datasource2.DataSource;
import io.yak.ops.datasource2.DataSourceChange;
import io.yak.ops.datasource2.DataSourceProvider;
import io.yak.ops.datasource2.connector.DataSourceInfo;
import io.yak.ops.datasource2.connector.DataSourceOperations;
import io.yak.ops.datasource2.connector.HasPropertyMetadata;
import io.yak.ops.datasource2.credential.CredentialStore;
import io.yak.ops.datasource2.datasource.DataSourceAuthorizer.Action;
import io.yak.ops.datasource2.exceptions.DataSourceException;
import io.yak.ops.datasource2.exceptions.NoSuchDataSourceException;
import io.yak.ops.datasource2.exceptions.UnsupportedCapabilityException;
import io.yak.ops.datasource2.listener.DataSourceEventDispatcher;
import io.yak.ops.datasource2.listener.event.AlterDataSourceEvent;
import io.yak.ops.datasource2.listener.event.CreateDataSourceEvent;
import io.yak.ops.datasource2.listener.event.DropDataSourceEvent;
import io.yak.ops.datasource2.meta.DataSourceEntity;
import io.yak.ops.datasource2.session.DataSourceSession;
import io.yak.ops.datasource2.storage.DataSourceStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import java.util.logging.Logger;

/** Project-scoped registration and runtime lifecycle. Only descriptors are shared across sources. */
public final class DataSourceManager implements DataSourceDispatcher, AutoCloseable {

    private static final Logger LOG = Logger.getLogger(DataSourceManager.class.getName());

    private final Map<String, DataSourceProvider> providers;
    private final DataSourceStore store;
    private final CredentialStore credentials;
    private final DataSourceAuthorizer authorizer;
    private final DataSourceEventDispatcher events;
    private final ConcurrentMap<String, DataSourceRuntime> runtimes = new ConcurrentHashMap<>();
    private final ReentrantReadWriteLock lifecycle = new ReentrantReadWriteLock();
    private boolean closed;

    public DataSourceManager(ClassLoader loader, DataSourceStore store, CredentialStore credentials,
                             DataSourceAuthorizer authorizer, DataSourceEventDispatcher events) {
        this.store = Objects.requireNonNull(store, "store");
        this.credentials = Objects.requireNonNull(credentials, "credentials");
        this.authorizer = Objects.requireNonNull(authorizer, "authorizer");
        this.events = Objects.requireNonNull(events, "events");
        Map<String, DataSourceProvider> discovered = new LinkedHashMap<>();
        for (DataSourceProvider provider : ServiceLoader.load(DataSourceProvider.class, loader)) {
            String key = provider.shortName();
            if (key == null || key.trim().isEmpty() || discovered.putIfAbsent(key, provider) != null) {
                throw new IllegalStateException("Invalid or duplicate data source provider: " + key);
            }
        }
        this.providers = Collections.unmodifiableMap(discovered);
    }

    public Set<String> providerNames() {
        return providers.keySet();
    }

    @Override
    public DataSourceProvider provider(String shortName) {
        DataSourceProvider provider = providers.get(shortName);
        if (provider == null) {
            throw new IllegalArgumentException("Unknown data source provider: " + shortName);
        }
        return provider;
    }

    @Override
    public List<DataSource> listDataSources(long projectCode) {
        return withProject(projectCode, Action.READ, actor -> {
            List<DataSource> sources = new ArrayList<>();
            for (DataSourceEntity entity : store.list(projectCode)) {
                if (entity.source().projectCode() != projectCode) {
                    throw new IllegalStateException("Data source store returned a different project");
                }
                sources.add(entity.source());
            }
            return sources;
        });
    }

    @Override
    public DataSource loadDataSource(long projectCode, long dataSourceId) {
        return withProject(projectCode, Action.READ, actor -> find(projectCode, dataSourceId).source());
    }

    @Override
    public void testConnection(long projectCode, String provider, Map<String, String> properties) {
        withProject(projectCode, Action.TEST, actor -> {
            DataSource probe = DataSourceRegistration.create(projectCode, 0, "probe", provider, actor);
            test(new DataSourceRegistration(probe, null, properties, Collections.emptyMap()));
            return null;
        });
    }

    @Override
    public void testConnection(long projectCode, long dataSourceId) {
        withProject(projectCode, Action.TEST, actor -> {
            test(find(projectCode, dataSourceId));
            return null;
        });
    }

    private void test(DataSourceInfo info) {
        try (DataSourceOperations operations = initialize(info)) {
            operations.testConnection();
        }
    }

    @Override
    public DataSource createDataSource(long projectCode, String name, String provider, Map<String, String> properties) {
        return withProject(projectCode, Action.CREATE, actor -> {
            DataSource source = DataSourceRegistration.create(projectCode, store.nextId(), name, provider, actor);
            save(source, null, new LinkedHashMap<>(properties), new LinkedHashMap<>());
            events.dispatch(new CreateDataSourceEvent(projectCode, source.id()));
            return source;
        });
    }

    @Override
    public DataSource alterDataSource(long projectCode, long dataSourceId, DataSourceChange change) {
        return withProject(projectCode, Action.ALTER, actor -> {
            DataSourceEntity current = find(projectCode, dataSourceId);
            if (current.source().version() != change.expectedVersion()) {
                throw new DataSourceException("Stale data source version");
            }
            Map<String, String> properties = new LinkedHashMap<>(current.properties());
            Map<String, String> references = new LinkedHashMap<>(current.credentialReferences());
            for (String key : change.removedProperties()) {
                if (change.updatedProperties().containsKey(key)) {
                    throw new IllegalArgumentException("Cannot set and remove the same property");
                }
                properties.remove(key);
                references.remove(key);
            }
            change.updatedProperties().keySet().forEach(references::remove);
            properties.putAll(change.updatedProperties());
            DataSource source = DataSourceRegistration.nextVersion(current.source(), actor);
            save(source, current, properties, references);
            events.dispatch(new AlterDataSourceEvent(projectCode, dataSourceId));
            return source;
        });
    }

    private void save(DataSource source, DataSourceEntity previous, Map<String, String> properties,
                      Map<String, String> references) {
        DataSourceProvider plugin = provider(source.provider());
        if (!(plugin instanceof HasPropertyMetadata)) {
            throw new UnsupportedCapabilityException("Provider must declare connection properties");
        }
        try (RegistrationCredentials staged = new RegistrationCredentials(credentials, source)) {
            staged.stage(((HasPropertyMetadata) plugin).propertiesMetadata(), properties, references);
            DataSourceEntity entity = new DataSourceRegistration(source,
                    previous == null ? null : previous.description(), properties, references);
            DataSourceOperations operations = initialize(entity);
            AtomicReference<DataSourceRuntime> retired = new AtomicReference<>();
            try {
                operations.validateOnCreate();
                DataSourceRuntime runtime = new DataSourceRuntime(source, operations);
                runtimes.compute(key(source.projectCode(), source.id()), (key, current) -> {
                    if (previous == null) {
                        store.insert(entity);
                    } else {
                        store.update(entity, previous.source().version());
                    }
                    retired.set(current);
                    return runtime;
                });
            } catch (RuntimeException | Error failure) {
                closeOnFailure(operations, failure);
                throw failure;
            }
            staged.commit();
            retire(retired.get());
            if (previous != null) {
                removeCredentials(previous, references);
            }
        }
    }

    @Override
    public void dropDataSource(long projectCode, long dataSourceId) {
        withProject(projectCode, Action.DROP, actor -> {
            DataSourceEntity entity = find(projectCode, dataSourceId);
            store.delete(projectCode, dataSourceId, entity.source().version());
            invalidate(projectCode, dataSourceId);
            removeCredentials(entity, Collections.emptyMap());
            events.dispatch(new DropDataSourceEvent(projectCode, dataSourceId));
            return null;
        });
    }

    private void removeCredentials(DataSourceEntity previous, Map<String, String> retained) {
        for (String reference : previous.credentialReferences().values()) {
            if (!retained.containsValue(reference)) {
                try {
                    credentials.delete(previous.source().projectCode(), previous.source().id(), reference);
                } catch (RuntimeException e) {
                    // The registration change is already committed. Never log a secret reference.
                    LOG.warning("Failed to remove a retired credential for data source "
                            + key(previous.source().projectCode(), previous.source().id()));
                }
            }
        }
    }

    @Override
    public <S extends DataSourceSession> S openSession(long projectCode, long dataSourceId, Class<S> sessionType) {
        DataSourceLease lease =
                withProject(projectCode, Action.OPEN_SESSION, actor -> acquire(projectCode, dataSourceId));
        try {
            return lease.operations().openSession(sessionType, lease::close);
        } catch (RuntimeException | Error failure) {
            closeOnFailure(lease, failure);
            throw failure;
        }
    }

    private DataSourceLease acquire(long projectCode, long dataSourceId) {
        String key = key(projectCode, dataSourceId);
        try {
            return runtimes.compute(key, (ignored, current) -> {
                DataSourceEntity entity = find(projectCode, dataSourceId);
                if (!entity.source().enabled()) {
                    throw new NoSuchDataSourceException("Unavailable data source: " + dataSourceId);
                }
                if (current != null && current.matches(entity.source())) {
                    return current.retain();
                }
                DataSourceRuntime fresh = new DataSourceRuntime(entity.source(), initialize(entity));
                retire(current);
                return fresh.retain();
            });
        } catch (NoSuchDataSourceException e) {
            invalidate(projectCode, dataSourceId);
            throw e;
        }
    }

    private void invalidate(long projectCode, long dataSourceId) {
        retire(runtimes.remove(key(projectCode, dataSourceId)));
    }

    private static void retire(DataSourceRuntime runtime) {
        if (runtime != null) {
            try {
                runtime.close();
            } catch (RuntimeException e) {
                LOG.warning("Failed to close retired data source runtime " + runtime.identity());
            }
        }
    }

    private DataSourceOperations initialize(DataSourceInfo info) {
        DataSourceOperations operations = provider(info.source().provider()).newOps();
        try {
            operations.initialize(info, credentials);
            return operations;
        } catch (RuntimeException | Error failure) {
            closeOnFailure(operations, failure);
            throw failure;
        }
    }

    private DataSourceEntity find(long projectCode, long id) {
        return store.find(projectCode, id)
                .filter(entity -> entity.source().projectCode() == projectCode && entity.source().id() == id)
                .orElseThrow(() -> new NoSuchDataSourceException("Data source not found: " + id));
    }

    private <T> T withProject(long projectCode, Action action, Function<String, T> operation) {
        lifecycle.readLock().lock();
        try {
            if (closed) {
                throw new IllegalStateException("Data source manager is closed");
            }
            String actor = authorizer.authorize(projectCode, action);
            if (actor == null || actor.trim().isEmpty()) {
                throw new SecurityException("Project access denied");
            }
            return operation.apply(actor);
        } finally {
            lifecycle.readLock().unlock();
        }
    }

    private static String key(long projectCode, long id) {
        return projectCode + "/" + id;
    }

    private static void closeOnFailure(AutoCloseable resource, Throwable failure) {
        try {
            resource.close();
        } catch (Exception closeFailure) {
            failure.addSuppressed(closeFailure);
        }
    }

    @Override
    public void close() {
        lifecycle.writeLock().lock();
        try {
            closed = true;
            DataSourceException failure = null;
            for (DataSourceRuntime runtime : runtimes.values()) {
                try {
                    runtime.close();
                } catch (RuntimeException e) {
                    if (failure == null) {
                        failure = new DataSourceException("Failed to close data source runtimes");
                    }
                    failure.addSuppressed(e);
                }
            }
            runtimes.clear();
            if (failure != null) {
                throw failure;
            }
        } finally {
            lifecycle.writeLock().unlock();
        }
    }
}
