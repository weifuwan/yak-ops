# JDBC Sink P0–P2 修改清单

范围：`yak-ops-cdc-pipeline-connector-jdbc-core` 的 JDBC Pipeline Sink。底层批量执行继续复用 Flink JDBC Connector 3.3.0-1.20，不复制 Flink 的 JDBC 执行器。

## P0：资源管理与批次可靠性

| 类 | 修改 |
|---|---|
| `sink/v2/JdbcWriter` | 将刷新调度提升到 Sink Subtask 级；所有表 Writer 由一个调度线程串行 flush；禁用每个 `JdbcOutputFormat` 自己的 interval scheduler；同步 write/flush，异步刷新失败在下一次写入或 flush 时传播；最终关闭时先停调度器、关闭表 Writer，再关闭连接池。 |
| `connection/JdbcConnectionFactory` | 同一 Sink Subtask 的表 Writer 共用一个 Hikari 池；每个表 Writer 使用独立的池连接租约，关闭时归还连接；连接池上限受 `connection.pool.size` 控制。 |
| `internal/writer/JdbcTableWriterRegistry` | 保留 LRU 与失败时不丢 Writer 的现有策略；实际可打开表数限制为 `min(write.max-open-tables, connection.pool.size)`。 |
| `internal/executor/BatchedStatementExecutor` | 缓存批次准备状态和 Upsert/Delete 阶段进度；Delete 阶段失败重试时不重新提交已成功的 Upsert；关闭两个 Statement 时都尝试释放并聚合异常。 |
| `BatchedStatementExecutorTest` | 增加 Upsert 成功、Delete 失败、重试只执行 Delete 的故障注入测试；增加双 Statement 关闭失败测试。 |
| `JdbcWriterLifecycleTest` | 验证一个 Writer 级定时器能刷新表 Writer，且关闭时释放连接 Provider。 |

## P1：事务与交付语义

| 类 / 文档 | 修改 |
|---|---|
| `sink/JdbcDataSink` | 明确当前构建路径是 `buildAtLeastOnce`，不将其描述为 Exactly Once。 |
| `JdbcWriter` / `BatchedStatementExecutor` | 保留成功阶段进度，避免同一运行尝试中因 Delete 失败而重复提交已成功的 Upsert。 |
| 本 README | 明确当前没有 `StatefulSink`、`TwoPhaseCommittingSink`、XA 或 Checkpoint 事务；Upsert 与 Delete 是独立 JDBC 批次，不是一个原子事务；任务恢复和不确定网络失败仍可能重放，因此主键 Upsert/Delete 必须幂等。 |

不在本次加入 XA。XA 需要按目标数据库/驱动验证 XADataSource、事务恢复、Checkpoint 状态和多表共享事务边界，不能仅通过设置 autoCommit=false 冒充 Exactly Once。

## P2：配置、异常与指标语义

| 类 | 修改 |
|---|---|
| `config/JdbcSinkConfig` | Builder 默认值与 `JdbcSinkOptions` 对齐；对连接池大小、超时、批量大小、刷新间隔和重试次数做边界校验。 |
| `options/JdbcSinkOptions` | 说明连接池按 Catalog / Sink Subtask 分别创建；明确重试次数含义与打开表上限。 |
| `connection/JdbcConnectionFactory` | 连接重试按“初次连接 + 配置的重试次数”执行；池使用按需创建连接，避免空闲池预先占用连接。 |
| `internal/JdbcOutputFormatBuilder` | 清理重复导入，保留 Flink JDBC OutputFormat 与 Statement Executor 的职责边界。 |
| `sink/v2/JdbcTableWriter` | 保留现有 `numCommittedRecords` 指标名，语义为成功 flush 的 CDC 输入事件数，不将其误解为去重后的物理行数。 |
| 测试 | 补充配置默认值、非法参数和连接 Provider 生命周期测试；保留现有指标成功 flush 后才增加的测试。 |

## 明确不做

- 不实现 XA Exactly Once。
- 不改离线同步、Doris Sink、前端和运维页面。
- 不复制或重写 Flink JDBC 的 `JdbcOutputFormat`、`SimpleBatchStatementExecutor`、`JdbcConnectionProvider`。
- 不改变无主键表的现有写入语义；不对 append-only 数据做主键归并。
