package org.apache.flink.cdc.connectors.jdbc.sink;

import org.apache.flink.cdc.common.event.AddColumnEvent;
import org.apache.flink.cdc.common.event.AlterColumnTypeEvent;
import org.apache.flink.cdc.common.event.CreateTableEvent;
import org.apache.flink.cdc.common.event.DropColumnEvent;
import org.apache.flink.cdc.common.event.DropTableEvent;
import org.apache.flink.cdc.common.event.RenameColumnEvent;
import org.apache.flink.cdc.common.event.SchemaChangeEvent;
import org.apache.flink.cdc.common.event.TruncateTableEvent;
import org.apache.flink.cdc.common.exceptions.SchemaEvolveException;
import org.apache.flink.cdc.common.exceptions.UnsupportedSchemaChangeEventException;
import org.apache.flink.cdc.common.sink.MetadataApplier;
import org.apache.flink.cdc.connectors.jdbc.catalog.JdbcCatalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.TimeUnit;

/** Applies schema changes to the JDBC target catalog. */
public class JdbcMetadataApplier implements MetadataApplier {
    private static final Logger LOG = LoggerFactory.getLogger(JdbcMetadataApplier.class);

    private final JdbcCatalog catalog;

    public JdbcMetadataApplier(JdbcCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public void applySchemaChange(SchemaChangeEvent event) {
        long start = System.nanoTime();
        try {
            if (event instanceof CreateTableEvent) {
                catalog.createTable((CreateTableEvent) event, true);
            } else if (event instanceof AddColumnEvent) {
                catalog.addColumn((AddColumnEvent) event);
            } else if (event instanceof DropColumnEvent) {
                catalog.dropColumn((DropColumnEvent) event);
            } else if (event instanceof RenameColumnEvent) {
                catalog.renameColumn((RenameColumnEvent) event);
            } else if (event instanceof AlterColumnTypeEvent) {
                catalog.alterColumnType((AlterColumnTypeEvent) event);
            } else if (event instanceof TruncateTableEvent) {
                catalog.truncateTable((TruncateTableEvent) event);
            } else if (event instanceof DropTableEvent) {
                catalog.dropTable((DropTableEvent) event, true);
            } else {
                throw new UnsupportedSchemaChangeEventException(event);
            }
            LOG.info(
                    "Applied {} to JDBC table {}, durationMs={}",
                    event.getClass().getSimpleName(),
                    event.tableId(),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        } catch (Exception ex) {
            throw new SchemaEvolveException(event, "Failed to apply schema change event.", ex);
        }
    }

    @Override
    public void close() {
        catalog.close();
    }
}
