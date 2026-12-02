package io.yak.ops.tools.datasource.utils;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SchemaUtilsTest {

    @Test
    void testSchemaBaselineVersion() throws Exception {
        Assertions.assertEquals("2.0.0", SchemaUtils.getSchemaVersion());
    }
}
