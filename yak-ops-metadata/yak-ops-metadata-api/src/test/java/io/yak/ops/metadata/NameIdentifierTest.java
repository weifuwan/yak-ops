package io.yak.ops.metadata;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NameIdentifierTest {

    @Test
    void distinguishesDorisCatalogsUnderOneDataSource() {
        Namespace root = Namespace.root(12, 34);
        NameIdentifier hot = patient(root, "internal");
        NameIdentifier lake = patient(root, "iceberg_catalog");
        NameIdentifier same = patient(Namespace.root(12, 34), "internal");

        Assertions.assertNotEquals(hot, lake);
        Assertions.assertEquals(hot, same);
        Assertions.assertEquals(hot.hashCode(), same.hashCode());
        Assertions.assertTrue(root.levels().isEmpty());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> hot.namespace().levels().clear());
    }

    @Test
    void scopesByProjectDataSourceAndLevelType() {
        Namespace root = Namespace.root(12, 34);
        Assertions.assertNotEquals(patient(root, "internal"), patient(Namespace.root(13, 34), "internal"));
        Assertions.assertNotEquals(patient(root, "internal"), patient(Namespace.root(12, 35), "internal"));
        Assertions.assertNotEquals(root.child(NamespaceLevel.SCHEMA, "ods"),
                root.child(NamespaceLevel.DATABASE, "ods"));
    }

    @Test
    void preservesDotsAndNestedIcebergNamespaces() {
        Namespace root = Namespace.root(12, 34);
        Namespace one = root.child(NamespaceLevel.NAMESPACE, "a.b");
        Namespace two = root.child(NamespaceLevel.NAMESPACE, "a").child(NamespaceLevel.NAMESPACE, "b");
        Assertions.assertNotEquals(one, two);
        Assertions.assertEquals("a.b", one.levels().get(0).name());
        Assertions.assertEquals("a.b", NameIdentifier.of(two, "a.b").name());
        Assertions.assertThrows(IllegalArgumentException.class, () -> NameIdentifier.of(one, "  "));
    }

    private NameIdentifier patient(Namespace root, String catalog) {
        return NameIdentifier.of(root.child(NamespaceLevel.CATALOG, catalog).child(NamespaceLevel.DATABASE, "ods"),
                "patient");
    }
}
