# Yak Ops 数据源

`jdbc-mysql` 已实现连接测试、注册校验和 JDBC 会话。其他插件提供属性和能力声明。元数据浏览由 [yak-ops-metadata](../yak-ops-metadata) 负责。

## 代码入口

| 目录 | 职责 |
| --- | --- |
| [yak-ops-datasource2-api](yak-ops-datasource2-api/src/main/java/io/yak/ops/datasource2) | `SupportsDataSources` 管理注册，`DataSourceAccess` 获取公开信息和会话，`DataSourceProvider.newOps()` 创建独立的运行实例。 |
| [yak-ops-datasource2-core](yak-ops-datasource2-core/src/main/java/io/yak/ops/datasource2) | `DataSourceManager` 按项目、数据源 ID 和配置版本管理实例。 |
| [datasource-jdbc-common](providers/datasource-jdbc-common/src/main/java/io/yak/ops/datasource2/jdbc) | `JdbcDataSourceOperations` 管理 DBCP2 连接池、探测和参数化 SQL 会话。 |
| [datasource-jdbc-mysql](providers/datasource-jdbc-mysql/src/main/java/io/yak/ops/datasource2/mysql) | `MySQLDataSource` 声明插件，`MySQLDataSourceOperations` 处理 Connector/J、地址、列库校验和会话重置。 |

## MySQL 连接属性

| 属性 | 默认值 | 说明 |
| --- | --- | --- |
| `host`、`port`、`username` | 必填 | 单个主机、端口和数据库账号。插件固定使用 MySQL Connector/J，拒绝自定义驱动和任意 JDBC 参数。 |
| `database` | 空 | 留空可连接整个实例，填写后作为默认库。可访问范围由 MySQL 账号权限决定。 |
| `password` | 空 | 敏感字段。注册时交由凭证存储保管，配置中只保留引用。 |
| `verify-on-create` | `true` | 保存新配置前用独立连接检查可用性。设为 `false` 仍会校验配置并加载驱动。 |
| `jdbc.pool.min-size`、`jdbc.pool.max-size`、`jdbc.pool.max-idle` | `0`、`10`、`8` | 最小空闲数、最大连接总数、最大空闲数。 |
| `jdbc.pool.max-wait-ms`、`jdbc.pool.connect-timeout-ms` | 均为 `30000` | 借连接的等待时间和建连超时，单位为毫秒。 |
| `jdbc.socket-timeout-ms` | `0` | 业务连接默认不限制读取时间。探测连接单独限制读取时间。 |
| `jdbc.pool.test-on-borrow` | `true` | 借出连接时使用驱动的 `Connection.isValid()` 校验。 |

## 注册与使用

宿主通过 `DataSourceManager` 构造方法提供插件类加载器、注册存储 `DataSourceStore`、凭证存储 `CredentialStore`、项目鉴权 `DataSourceAuthorizer` 和事件分发器。宿主负责分配 ID、项目内名称唯一性和版本条件写入。数据源插件通过 JAR 内的 `META-INF/services/io.yak.ops.datasource2.DataSourceProvider` 发现。

- `testConnection` 可测试表单属性或已保存的数据源。MySQL 会用临时连接读取 `DatabaseMetaData.getCatalogs()`，不写入注册信息和凭证。
- `createDataSource` 和 `alterDataSource` 会按属性声明暂存凭证。校验或存储失败时回收新凭证。修改使用 `expectedVersion` 防止覆盖并发更新。
- `openSession(projectCode, dataSourceId, SqlSession.class)` 按需借出连接。调用方用 try-with-resources 关闭会话。JDBC 插件内部可以申请 `JdbcSession`，底层连接由会话管理。
- 替换配置、删除数据源或关闭管理器时，旧实例在最后一个会话归还后关闭。公开的 `DataSource` 只携带身份、状态、版本和审计信息。

在仓库根目录执行 `./mvnw -pl :yak-ops-datasource2-jdbc-mysql -am compile` 可编译 MySQL 插件及依赖。
