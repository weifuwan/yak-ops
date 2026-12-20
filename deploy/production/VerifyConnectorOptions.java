import io.yak.ops.plugin.task.datasync.connector.ConnectorRegistry;

public final class VerifyConnectorOptions {
    public static void main(String[] args) {
        ConnectorRegistry registry = ConnectorRegistry.installed();
        // A missing provider descriptor must not let an empty registry pass verification.
        registry.sourceProfile("jdbc");
        registry.sinkProfile("jdbc");

        // Exercise the same defaults and option catalogs as the Data Sync API.
        for (var source : registry.sourceProviders()) {
            source.getInitialOptions();
            source.getOptions();
        }
        for (var sink : registry.sinkProviders()) {
            sink.getOptions();
        }
    }
}
