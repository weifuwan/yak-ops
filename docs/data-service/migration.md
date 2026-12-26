# 数据服务数据库迁移说明

数据服务表已经追加到三套初始化基线：

- `yak-ops-dao/src/main/resources/sql/yak-ops_mysql.sql`
- `yak-ops-dao/src/main/resources/sql/yak-ops_postgresql.sql`
- `yak-ops-dao/src/main/resources/sql/yak-ops_h2.sql`

新增表统一使用 `t_yak_ops_data_service_` 前缀：

- `t_yak_ops_data_service_api`
- `t_yak_ops_data_service_api_key`
- `t_yak_ops_data_service_documentation`
- `t_yak_ops_data_service_call_log`
- `t_yak_ops_data_service_rate_window`
- `t_yak_ops_data_service_call_log_hourly`
- `t_yak_ops_data_service_ip_access_policy`
- `t_yak_ops_data_service_ip_access_rule`
- `t_yak_ops_data_service_consumer`
- `t_yak_ops_data_service_consumer_api_grant`
- `t_yak_ops_data_service_consumer_ip_access_policy`
- `t_yak_ops_data_service_consumer_ip_access_rule`
- `t_yak_ops_data_service_api_version`
- `t_yak_ops_data_service_mask_policy`
- `t_yak_ops_data_service_alert_rule`
- `t_yak_ops_data_service_alert_event`

## Phase 2 增量字段

- `t_yak_ops_data_service_api` 新增：`published_version_id`、`published_version_no`、`draft_dirty`
- `t_yak_ops_data_service_call_log` 新增：`request_id`、`http_status`、`error_code` 及索引 `idx_yak_ops_data_service_log_request`

MySQL 存量环境示例：

```sql
ALTER TABLE t_yak_ops_data_service_api
  ADD COLUMN published_version_id BIGINT DEFAULT NULL,
  ADD COLUMN published_version_no INT DEFAULT NULL,
  ADD COLUMN draft_dirty TINYINT(1) NOT NULL DEFAULT 1;

ALTER TABLE t_yak_ops_data_service_call_log
  ADD COLUMN request_id VARCHAR(64) DEFAULT NULL,
  ADD COLUMN http_status INT DEFAULT NULL,
  ADD COLUMN error_code VARCHAR(32) DEFAULT NULL,
  ADD KEY idx_yak_ops_data_service_log_request (request_id);
```

PostgreSQL 存量环境示例：

```sql
ALTER TABLE t_yak_ops_data_service_api
  ADD COLUMN IF NOT EXISTS published_version_id BIGINT DEFAULT NULL,
  ADD COLUMN IF NOT EXISTS published_version_no INT DEFAULT NULL,
  ADD COLUMN IF NOT EXISTS draft_dirty BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE t_yak_ops_data_service_call_log
  ADD COLUMN IF NOT EXISTS request_id VARCHAR(64) DEFAULT NULL,
  ADD COLUMN IF NOT EXISTS http_status INT DEFAULT NULL,
  ADD COLUMN IF NOT EXISTS error_code VARCHAR(32) DEFAULT NULL;
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_request
  ON t_yak_ops_data_service_call_log(request_id);
```

再按对应基线 SQL 创建 `t_yak_ops_data_service_api_version`。存量 `enabled = true` 且
`published_version_id IS NULL` 的旧 API 仍可通过草稿路径兼容调用，建议在界面上重新发布一次生成 V1。

## Phase 2.1 增量（参数契约 / 响应自动解析 / 基础告警）

- **参数契约**：复用 `t_yak_ops_data_service_documentation.parameter_schema_json`，在既有参数文档 JSON
  中新增 `defaultValue`、`operator`（`EQ/NE/GT/GE/LT/LE/LIKE/IN`）、`location`（`QUERY/BODY`）字段；
  无需新增表或列。历史 JSON 缺少这些字段时按 `required=true`、`operator=EQ`、`location=QUERY` 兼容处理。
- **响应字段自动解析**：测试调用成功后会把 SQL 返回列及 JDBC 类型写回
  `t_yak_ops_data_service_documentation.response_schema_json`，并保留同名字段的说明与示例；
  同样无需 DDL 变更。
- **基础告警**：新增两张表，需在存量环境执行对应基线 SQL 末尾的建表与索引语句：
  - `t_yak_ops_data_service_alert_rule`：告警规则（指标、阈值、统计窗口、最小样本数、冷却时间、
    站内通知/Webhook 配置、最近触发时间）。
  - `t_yak_ops_data_service_alert_event`：告警事件与站内通知记录（观测值、阈值、样本数、Webhook 发送状态、
    已读状态）。

三套基线均已包含上述两张表的 `CREATE TABLE IF NOT EXISTS` / `CREATE INDEX IF NOT EXISTS` 语句，
直接重跑「Data Service」段落即可安全补齐。

## Phase 2.2 增量（消费方详情与用量）

- `t_yak_ops_data_service_call_log` 新增 `consumer_id` 列及索引
  `idx_yak_ops_data_service_log_consumer (project_code, consumer_id, create_time, id)`，
  用于按消费方聚合调用量、成功率、平均耗时与 API/Key 维度用量。
- 迁移后的新调用会自动写入 `consumer_id`；迁移前的历史日志该列为 `NULL`，消费方用量默认只统计
  带 `consumer_id` 的调用。如需回填历史数据，可按 `api_key_id` 关联 `t_yak_ops_data_service_api_key`：

MySQL：

```sql
ALTER TABLE t_yak_ops_data_service_call_log
  ADD COLUMN consumer_id BIGINT DEFAULT NULL,
  ADD KEY idx_yak_ops_data_service_log_consumer
    (project_code, consumer_id, create_time, id);

UPDATE t_yak_ops_data_service_call_log l
JOIN t_yak_ops_data_service_api_key k ON l.api_key_id = k.id
SET l.consumer_id = k.consumer_id
WHERE l.consumer_id IS NULL AND k.consumer_id IS NOT NULL;
```

PostgreSQL：

```sql
ALTER TABLE t_yak_ops_data_service_call_log
  ADD COLUMN IF NOT EXISTS consumer_id BIGINT DEFAULT NULL;
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_log_consumer
  ON t_yak_ops_data_service_call_log(project_code, consumer_id, create_time, id);

UPDATE t_yak_ops_data_service_call_log l
SET consumer_id = k.consumer_id
FROM t_yak_ops_data_service_api_key k
WHERE l.api_key_id = k.id AND l.consumer_id IS NULL AND k.consumer_id IS NOT NULL;
```

## Phase 2.3 增量（目录 / 标签 / 负责人 / 可见范围）

- `t_yak_ops_data_service_api` 新增：
  - `directory VARCHAR(128)`：API 目录（如 `/交易域/订单`）
  - `tags VARCHAR(500)`：标签 JSON 数组（最多 5 个、每个不超过 20 字）
  - `owner VARCHAR(64)`：负责人用户名
  - `visibility VARCHAR(16) NOT NULL DEFAULT 'PROJECT'`：`PROJECT`（项目可见）/ `PRIVATE`（仅负责人及项目管理员可见）
  - 索引 `idx_yak_ops_data_service_project_directory (project_code, directory)`

MySQL：

```sql
ALTER TABLE t_yak_ops_data_service_api
  ADD COLUMN directory VARCHAR(128) DEFAULT NULL,
  ADD COLUMN tags VARCHAR(500) DEFAULT NULL,
  ADD COLUMN owner VARCHAR(64) DEFAULT NULL,
  ADD COLUMN visibility VARCHAR(16) NOT NULL DEFAULT 'PROJECT',
  ADD KEY idx_yak_ops_data_service_project_directory (project_code, directory);
```

PostgreSQL：

```sql
ALTER TABLE t_yak_ops_data_service_api
  ADD COLUMN IF NOT EXISTS directory VARCHAR(128) DEFAULT NULL,
  ADD COLUMN IF NOT EXISTS tags VARCHAR(500) DEFAULT NULL,
  ADD COLUMN IF NOT EXISTS owner VARCHAR(64) DEFAULT NULL,
  ADD COLUMN IF NOT EXISTS visibility VARCHAR(16) NOT NULL DEFAULT 'PROJECT';
CREATE INDEX IF NOT EXISTS idx_yak_ops_data_service_project_directory
  ON t_yak_ops_data_service_api(project_code, directory);
```

存量 API 的 `visibility` 默认为 `PROJECT`；目录、标签、负责人为空，可在编辑页补充。

## Phase 2.4 增量（请求/响应过滤器）

- `t_yak_ops_data_service_api` 新增 `filter_config_json TEXT`：请求参数转换与响应字段裁剪/脱敏配置；
- `t_yak_ops_data_service_api_version` 新增 `filter_config_json TEXT`：发布版本快照中的过滤器配置，
  用于线上生效、版本对比与回滚恢复。

MySQL：

```sql
ALTER TABLE t_yak_ops_data_service_api
  ADD COLUMN filter_config_json TEXT DEFAULT NULL;

ALTER TABLE t_yak_ops_data_service_api_version
  ADD COLUMN filter_config_json TEXT DEFAULT NULL;
```

PostgreSQL：

```sql
ALTER TABLE t_yak_ops_data_service_api
  ADD COLUMN IF NOT EXISTS filter_config_json TEXT DEFAULT NULL;

ALTER TABLE t_yak_ops_data_service_api_version
  ADD COLUMN IF NOT EXISTS filter_config_json TEXT DEFAULT NULL;
```

存量 API 未配置过滤器时该列为空；发布新版本会把当前草稿的过滤器配置写入版本快照，
回滚历史版本会同时恢复该版本的过滤器配置。

## Phase 2.5 增量（可复用脱敏策略）

新增表 `t_yak_ops_data_service_mask_policy`：按项目维护可复用脱敏策略（内置策略 + 自定义策略），
API 过滤器通过 `policyId` 引用策略；策略修改会作用于引用它的 API，被引用的策略不可禁用或删除。

- 字段：`id`、`project_code`、`name`、`mask_type`、`pattern`、`replacement`、`description`、
  `builtin`、`enabled`、`create_time`、`update_time`
- 唯一约束：`UNIQUE(project_code, name)`
- 内置策略（手机号 / 邮箱 / 身份证号 / 姓名 / 银行卡号）会在项目首次查询脱敏策略时自动初始化。

MySQL：

```sql
CREATE TABLE IF NOT EXISTS `t_yak_ops_data_service_mask_policy` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `project_code` BIGINT NOT NULL,
  `name` VARCHAR(128) NOT NULL,
  `mask_type` VARCHAR(32) NOT NULL,
  `pattern` VARCHAR(300) DEFAULT NULL,
  `replacement` VARCHAR(100) DEFAULT NULL,
  `description` VARCHAR(500) DEFAULT NULL,
  `builtin` TINYINT(1) NOT NULL DEFAULT 0,
  `enabled` TINYINT(1) NOT NULL DEFAULT 1,
  `create_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_yak_ops_data_service_mask_policy_name` (`project_code`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

PostgreSQL：

```sql
CREATE TABLE IF NOT EXISTS t_yak_ops_data_service_mask_policy (
  id BIGSERIAL PRIMARY KEY,
  project_code BIGINT NOT NULL,
  name VARCHAR(128) NOT NULL,
  mask_type VARCHAR(32) NOT NULL,
  pattern VARCHAR(300) DEFAULT NULL,
  replacement VARCHAR(100) DEFAULT NULL,
  description VARCHAR(500) DEFAULT NULL,
  builtin BOOLEAN NOT NULL DEFAULT FALSE,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  create_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_yak_ops_data_service_mask_policy_name UNIQUE (project_code, name)
);
```

存量 API 过滤器中内联的 `type` / `pattern` / `replacement` 配置继续兼容；新配置保存后统一引用
`policyId`。

## Phase 2.6 增量（调用日志来源 IP）

- `t_yak_ops_data_service_call_log` 新增 `client_ip VARCHAR(64)`，记录调用来源 IP（优先取
  `X-Forwarded-For` / `X-Real-IP`，缺省为远端地址），用于排查 IP 白名单/黑名单拒绝原因。

MySQL：

```sql
ALTER TABLE t_yak_ops_data_service_call_log
  ADD COLUMN client_ip VARCHAR(64) DEFAULT NULL;
```

PostgreSQL：

```sql
ALTER TABLE t_yak_ops_data_service_call_log
  ADD COLUMN IF NOT EXISTS client_ip VARCHAR(64) DEFAULT NULL;
```

存量日志该列为空，新产生的调用记录会自动写入。

## 存量环境升级

当前分支的初始化工具只支持空库初始化，不执行完整历史增量迁移。已存在 `t_yak_ops_version`
数据的存量环境（如 MySQL / PostgreSQL）在升级前需要先按对应基线 SQL 文件末尾
「Data Service」段落的建表与索引语句补齐缺失的数据服务表；这些语句均使用
`CREATE TABLE IF NOT EXISTS` / `CREATE INDEX IF NOT EXISTS`，不会修改已有业务表。

为避免增量列缺失导致概览/日志接口启动后返回 500，数据服务模块启动时会执行表结构自检
（`DataServiceSchemaGuard`）：

- 对已存在的数据服务表，自动检测并补充缺失的增量列（如 `request_id`、`http_status`、
  `error_code`、`consumer_id`、`client_ip`、`filter_config_json`、`directory`、`tags` 等），
  在日志中打印 `[Data Service] 检测到数据库缺少增量列并已自动补充` 警告；
- 如果数据服务表本身缺失，不会自动执行建表 SQL，而是打印醒目 ERROR，提示执行本文件或对应
  基线 SQL 的 Data Service 段落；
- 如不希望应用启动时执行 DDL，可设置 `data-service.schema.auto-migrate=false`，此时仅打印缺失列提示，
  需按本文档的 Phase 2.x 手工执行 ALTER 语句。

启动日志若出现 `[Data Service] 数据库缺少数据服务表` 或
`[Data Service] 数据库增量列缺失且未自动补充`，请按日志提示处理后再使用数据服务功能。

新环境直接执行 `bin/init-schema.sh` 即可完整创建全部表。

## 说明

- `project_code` 对应现有 Yak Ops Project Code，不使用上游的 `project_id`。
- 调用日志的 `project_code` 为调用时快照，保留历史归属。
- 限流窗口、hourly rollup、IP 访问策略和调用方授权表由数据服务模块维护。
