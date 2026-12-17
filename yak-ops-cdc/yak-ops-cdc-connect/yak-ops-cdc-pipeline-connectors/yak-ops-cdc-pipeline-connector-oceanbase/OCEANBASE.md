# OceanBase Pipeline Connector

Upstream: [Apache Flink CDC release-3.7.0, flink-cdc-pipeline-connector-oceanbase](https://github.com/apache/flink-cdc/tree/release-3.7.0/flink-cdc-connect/flink-cdc-pipeline-connectors/flink-cdc-pipeline-connector-oceanbase).

All upstream Catalog, Sink, metadata/schema evolution, conversion, factory, utility and test files are included. The OceanBase source factory from Yak Ops is also registered here. Both source and sink use the identifier `oceanbase`, distinguished by their factory interfaces. The native OceanBase sink is migrated at the connector layer; Yak Ops Data Sync UI continues to advertise only its currently integrated sink types.

The pipeline artifact is deployed beside the MySQL CDC pipeline artifact so the source factory can reuse the shared reader. The shaded OceanBase artifact contains the OceanBase source factory and third-party OceanBase connector dependencies, with the vendor's overridden OceanBaseSink class excluded in favor of the upstream CDC implementation.
