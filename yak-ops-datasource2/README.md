# Yak Ops 数据源

这个模块负责数据源定义、插件发现和访问会话契约。它可以独立于 [元数据模块](../yak-ops-metadata) 构建。当前提供 SPI 描述和接口骨架，未接入数据库、凭证存储或应用入口。

## 代码入口

| 目录 | 职责 |
| --- | --- |
| [yak-ops-datasource2-api](yak-ops-datasource2-api/src/main/java/io/yak/ops/datasource2) | `DataSource` 描述项目内的数据源。管理方使用 `SupportsDataSources`，访问方使用 `DataSourceAccess`。 |
| [yak-ops-datasource2-core](yak-ops-datasource2-core/src/main/java/io/yak/ops/datasource2) | `DataSourceManager` 发现插件，`DataSourceStore`、`CredentialManager` 和 `DataSourceOperations` 定义存储、凭证和运行时边界。 |
| [providers](providers) | JDBC 公共层和各系统的配置、能力声明。 |

## 注册与访问

`ServiceLoader` 通过每个插件 JAR 内的 `META-INF/services/io.yak.ops.datasource2.DataSourceProvider` 发现实现。一个插件短名可以对应多个项目、多个数据源实例。短名需要与对应的元数据插件一致。SSH 只有连接插件。

`DataSource` 的公共视图只描述连接身份和状态。凭证引用由内部配置持有。调用方通过项目和数据源 ID 请求独立会话，并在操作结束后关闭会话。用户当前选择的 Doris Catalog 不属于共享连接定义。

## 验证

在仓库根目录执行 `./mvnw -f yak-ops-datasource2/pom.xml test`。测试不依赖数据库或 JDBC 驱动。
