package org.apache.flink.cdc.connectors.jdbc.reader;

import org.apache.flink.cdc.common.types.DataTypes;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.sql.Blob;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcSplitReaderTest {

    @Test
    void preservesBinaryValuesReturnedAsByteArrays() throws Exception {
        byte[] bytes = new byte[] {1, 2, 3};

        assertArrayEquals(
                bytes,
                (byte[]) JdbcSplitReader.convertValue(bytes, DataTypes.BYTES()));
    }

    @Test
    void copiesBinaryValuesReturnedAsByteBuffers() throws Exception {
        ByteBuffer buffer = ByteBuffer.wrap(new byte[] {0, 1, 2, 3});
        buffer.position(1);

        assertArrayEquals(
                new byte[] {1, 2, 3},
                (byte[]) JdbcSplitReader.convertValue(buffer, DataTypes.BYTES()));
        assertEquals(1, buffer.position());
    }

    @Test
    void freesBlobAfterReadingItsContents() throws Exception {
        byte[] bytes = new byte[] {4, 5, 6};
        AtomicBoolean freed = new AtomicBoolean();
        Blob blob =
                (Blob)
                        Proxy.newProxyInstance(
                                JdbcSplitReaderTest.class.getClassLoader(),
                                new Class<?>[] {Blob.class},
                                (proxy, method, args) -> {
                                    switch (method.getName()) {
                                        case "length":
                                            return (long) bytes.length;
                                        case "getBytes":
                                            return bytes;
                                        case "free":
                                            freed.set(true);
                                            return null;
                                        default:
                                            return null;
                                    }
                                });

        assertArrayEquals(
                bytes,
                (byte[]) JdbcSplitReader.convertValue(blob, DataTypes.BYTES()));
        assertTrue(freed.get());
    }

    @Test
    void rejectsBinaryValuesThatWouldOtherwiseBeSilentlyStringified() {
        assertThrows(
                SQLException.class,
                () -> JdbcSplitReader.convertValue(new Object(), DataTypes.BYTES()));
    }

    @Test
    void rejectsBlobsLargerThanTheSupportedByteArraySizeAndStillFreesThem() {
        AtomicBoolean freed = new AtomicBoolean();
        Blob blob =
                (Blob)
                        Proxy.newProxyInstance(
                                JdbcSplitReaderTest.class.getClassLoader(),
                                new Class<?>[] {Blob.class},
                                (proxy, method, args) -> {
                                    switch (method.getName()) {
                                        case "length":
                                            return (long) Integer.MAX_VALUE + 1L;
                                        case "free":
                                            freed.set(true);
                                            return null;
                                        default:
                                            return null;
                                    }
                                });

        assertThrows(
                SQLException.class,
                () -> JdbcSplitReader.convertValue(blob, DataTypes.BYTES()));
        assertTrue(freed.get());
    }
}
