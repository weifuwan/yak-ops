# Yak Ops 元数据

[metadata-api](yak-ops-metadata-api/src/main/java/io/yak/ops/metadata) 定义元数据对象和访问契约。[metadata-core](yak-ops-metadata-core/src/main/java/io/yak/ops/metadata) 负责解析插件、校验操作范围和分发请求。跨模块依赖仅限 [datasource2-api](../yak-ops-datasource2/yak-ops-datasource2-api)。实际数据库读取和实体持久化仍是扩展接口。

## 目录入口

`CatalogManager.resolve` 通过调用方提供的 `DataSourceAccess` 获取项目内已授权的数据源，按插件短名选择 `CatalogProvider`。目录解析不需要复制连接属性或建立会话。插件通过 `META-INF/services/io.yak.ops.metadata.CatalogProvider` 声明。

| 插件短名 | 命名空间层级 | 对象 |
| --- | --- | --- |
| jdbc-doris | CATALOG → DATABASE | 表、视图 |
| jdbc-mysql | DATABASE | 表、视图 |
| jdbc-postgresql | DATABASE → SCHEMA | 表、视图 |
| iceberg | NAMESPACE，可嵌套 | 表、视图 |
| kafka | 根目录 | Topic |

## 对象地址

`Namespace.root` 包含项目和数据源 ID。每个子级独立保留类型和名称，名称中的点不会被拆分。`NameIdentifier` 在命名空间上追加对象名。`MetadataObject` 还区分对象类型。

例如，同一个数据源的 `internal.ods.patient` 和 `iceberg_catalog.ods.patient` 是两个地址。这里的第一层表示 Doris 内部的 Catalog，和接入 Doris 的元数据插件是两个概念。地址只用来定位对象。跨来源的物理表身份需要独立证据。

## 验证

在仓库根目录执行 `./mvnw -pl :yak-ops-metadata-jdbc-doris -am test`，涵盖路径语义、请求分发和 Doris 插件匹配。
