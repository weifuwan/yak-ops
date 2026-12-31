package io.yak.ops.metadata.catalog.doris;

import io.yak.ops.datasource2.Audit;
import io.yak.ops.datasource2.DataSource;
import io.yak.ops.datasource2.DataSourceAccess;
import io.yak.ops.datasource2.session.DataSourceSession;
import io.yak.ops.metadata.Catalog;
import io.yak.ops.metadata.MetadataObject;
import io.yak.ops.metadata.NamespaceLevel;
import io.yak.ops.metadata.catalog.CatalogManager;
import io.yak.ops.metadata.exceptions.NoSuchCatalogException;

import java.util.Arrays;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DorisCatalogTest {

    private final CatalogManager manager = new CatalogManager(getClass().getClassLoader());
    private final Registration source = new Registration();

    @Test
    void matchesCatalogUsingOnlyPublicDataSourceApi() {
        Catalog catalog = manager.resolve(source, 7, 9);
        Assertions.assertEquals(Arrays.asList(NamespaceLevel.CATALOG, NamespaceLevel.DATABASE),
                catalog.namespaceLevels());
        Assertions.assertTrue(catalog.objectTypes().contains(MetadataObject.Type.TABLE));
    }

    @Test
    void rejectsDisabledAndMismatchedRegistrations() {
        source.enabled = false;
        Assertions.assertThrows(NoSuchCatalogException.class, () -> manager.resolve(source, 7, 9));
        source.enabled = true;
        Assertions.assertThrows(NoSuchCatalogException.class, () -> manager.resolve(source, 8, 9));
        Assertions.assertThrows(NoSuchCatalogException.class, () -> manager.resolve(source, 7, 10));
    }

    @Test
    void neverFallsBackToDorisForAConnectionOnlyProvider() {
        source.provider = "ssh";
        Assertions.assertThrows(NoSuchCatalogException.class, () -> manager.resolve(source, 7, 9));
    }

    private static final class Registration implements DataSourceAccess, DataSource {

        private boolean enabled = true;
        private String provider = "jdbc-doris";

        @Override
        public DataSource loadDataSource(long projectCode, long dataSourceId) {
            return this;
        }

        @Override
        public <S extends DataSourceSession> S openSession(long projectCode, long dataSourceId, Class<S> type) {
            throw new AssertionError("Resolving a provider must not open a session");
        }

        @Override
        public long projectCode() {
            return 7;
        }

        @Override
        public long id() {
            return 9;
        }

        @Override
        public String name() {
            return "doris_prod";
        }

        @Override
        public boolean enabled() {
            return enabled;
        }

        @Override
        public String provider() {
            return provider;
        }

        @Override
        public long version() {
            return 1;
        }

        @Override
        public Audit auditInfo() {
            throw new AssertionError("Resolving a provider must not load audit details");
        }
    }
}
