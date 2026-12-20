# CDC 插件打包和排查

## 运行时边界

API 和 Worker 从各自的 `plugins/cdc` 发现连接器。每个目录共享一个插件加载器。
MySQL 和 OceanBase 共用 MySQL Reader，JDBC Source 和 Sink 共用 JDBC 运行时。
Flink 在运行作业时将所选目录的 JAR 合并到同一个 JobGraph。
因此需要同时检查目录内的重复类和 Source、Sink 组合后的重复类。

`ConnectorClassLoadingPolicy` 统一插件发现、Composer 和 MiniCluster 的类加载策略。
Flink API、CDC Common、Composer、Runtime 和日志接口由宿主提供。
插件实现及其私有依赖优先从当前作业加载。
将 `org.apache.flink.cdc.composer.flink.FlinkEnvironmentUtils` 的日志级别设为 DEBUG，
可查看 Factory 的类名、加载器、代码来源和加入作业的 JAR。

## 构建和覆盖

Pipeline 父 POM 统一管理 Shade 版本和主产物。子模块复用根 POM 的
`default` execution，Assembly 只消费主 JAR。调整依赖后从根目录干净构建。

```bash
bash mvnw -pl :yak-ops-cdc-pipeline-connector-mysql,:yak-ops-cdc-pipeline-connector-postgres -am clean package -DskipTests
```

MySQL 和 PostgreSQL 在 `prepare-package` 阶段运行
[PrepareDebezium.java](yak-ops-cdc-connect/yak-ops-cdc-pipeline-connectors/PrepareDebezium.java)。
它读取 Maven 运行时依赖中的原始 Debezium、MySQL Binlog 和 CDC 源码模块 JAR，
按完整的 class 路径做差集。只有确实重复、且归属已审核的类由 CDC 实现替换。
内部类也按完整路径匹配。`MySqlStreamingChangeEventSourceMetrics` 是独立类型，应保留。

Shade 从 `target/debezium-classes.jar` 读取剩下的原始类，从 CDC 源码模块读取补丁类，
从原始依赖保留资源与 SPI，并对合并后的字节码应用 relocation。
`META-INF/yak-ops/debezium-classes` 记录每个类的输入 JAR。
升级上游时，构建若提示新增或缺少覆盖类，应先对比源码及签名，再调整对应的覆盖清单。
请勿将原始 Debezium JAR 放入宿主 libs。

## 验证发行包

`build-production.sh` 和 `build-standalone.sh` 会执行打包验证，即使 Maven 跳过了单测。
已有分发包可单独执行以下命令，参数为该服务的 libs 目录。

```bash
bash deploy/standalone/verify-cdc-packaging.sh yak-ops-dist/target/yak-ops-2.0.2-bin/worker-server/libs
```

API 使用 `--static-only`。静态检查覆盖 SPI、关键构造方法、类来源索引、宿主泄漏、
插件组合下的不同字节码，以及 CDC Connector、Debezium 和 Binlog 命名空间内的直接引用。
Worker 和 Standalone 还在本机 MiniCluster 中分别提交 MySQL、OceanBase、PostgreSQL、
JDBC 到 JDBC 的单条数据探测作业，验证 TaskManager 能加载 Factory、读取器和指标类型。
探测作业不连接数据库。发布前仍需在目标环境验证快照、增删改、断点恢复和实际 Sink 写入。
