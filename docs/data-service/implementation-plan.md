# 数据服务（Data Service）当前分支实现方案

Status: Proposed（方案评审稿）

参考实现：上游 `weifuwan/yak-ops` tag `v0.1.0` 的
`yak-ops-business/yak-ops-business-data-service`（含同版本 Data Development 的
`DevelopmentDataServiceNodeSourceProvider` 与前端 `data-service` 页面）。

本文基于当前分支 `commercial/2.0.2` 的代码结构、开发规范和部署方式，给出将上游数据服务能力
迁入当前分支的详细设计。实现前先按本文完成范围与关键决策确认；落地时同步更新
`UPSTREAM-CHANGES.md`。

---

## 1. 目标与结论摘要

### 1.1 目标

在当前分支实现「数据服务」完整能力：

- 将数据源上的只读 SQL 发布为稳定、可调用的 HTTP API；
- 服务定义、启停、路径全局唯一和 Runtime 代际管理；
- 单条 `SELECT` 校验、命名参数安全绑定、分页、最大行数和超时；
- IP/CIDR 黑白名单、API Key、调用方（Consumer）、集群共享每分钟限流；
- 节点本地结果缓存与熔断保护；
- 调用审计脱敏、调用日志、运行概览、小时 rollup 与保留期维护；
- API 文档、OpenAPI 3.0.3 输出；
- 管理面与公网调用面分离，并满足当前分支 Project 隔离和审计要求；
- 前端提供 API 集市、API 详情/编辑、API 调用（调用方与凭证）、API 调试、运行概览、调用记录；
- **公网调用与 Runtime 运行在独立的 `data-service-server` 进程**，不依赖 API 进程的 JVM、线程池和稳定性。

### 1.2 核心结论

1. **进程隔离**：新增独立部署单元 `data-service-server`（生产发行、Docker 镜像、Compose 服务、
   Gateway 路由都独立）；API 进程只承载管理面 CRUD、Project 权限和审计，不在 API 进程中执行用户 SQL。
2. **模块拆分**：
   - `yak-ops-data-service`（父模块）
     - `yak-ops-data-service-core`：领域模型、管理/访问/执行/Runtime/观测/文档服务实现，不依赖
       `yak-ops-api`；
     - `yak-ops-data-service-server`：独立 Spring Boot 进程，承载公网调用 HTTP、内部 RPC、
       Runtime 缓存/熔断、限流执行、审计写入和后台维护任务。
   - `yak-ops-extract/yak-ops-extract-data-service`：API 与 DataServiceServer 的内部 RPC 契约。
   - `yak-ops-dao`：新增数据服务实体、Mapper、DAO（遵守 `AGENTS.md` 第 20–26 条）。
   - `yak-ops-api`：新增管理面 Controller、AuditType、OperatorLog 和权限/异常适配。
3. **源定义适配**：当前分支不存在上游的 Data Development `DATA_SERVICE` Node / Revision / Provider
   模型，V1 在数据服务内直接编排「数据源 + SQL + 参数契约」（服务端校验 SQL 与数据源归属）。
   保留 `DataServiceSourceProvider` SPI 与来源字段，后续如引入数据开发节点再接入 Provider。
4. **技术栈适配**：当前分支是 Java 8 / Spring Boot 2.7.x / `javax.servlet` / MyBatis-Plus 3.5.x /
   无 Flyway；上游是 Java 21 / Spring Boot 3.3 / `jakarta` / record / Flyway。迁移时统一改写为
   Java 8 POJO、javax、现有 `Result<T>`/`BaseController`/`ServiceException`/`Status`/`BaseDao`/
   `BaseServiceImpl`/日志与审计体系，不引入新的统一响应包装类。
5. **数据库适配**：表名统一加 `t_yak_ops_` 前缀（如
   `t_yak_ops_data_service_api`），Project 字段由 `project_id` 改为 `project_code`，同时维护
   MySQL / PostgreSQL / H2 三套初始化 SQL 和增量迁移文档。

---

## 2. 上游 v0.1.0 能力盘点

上游模块按能力组织（非传统 `controller/service/dao` 分层），核心能力如下：

| 能力 | 上游关键角色/类 | 说明 |
| --- | --- | --- |
| 定义与生命周期 | `DataServiceDefinition`、`DataServiceManager`、`DataServiceReader`、`DataServiceViewFactory` | 稳定服务 ID；全局唯一 path；`runtimeGeneration` 单调代际；启停、设置、删除 |
| 发布 | `DataServicePublisher`、`DataServicePublicationReader`、`DataServiceSourceRegistry`、`DataServiceSourceProvider` | 从不可变来源 Revision 发布/重新发布，固定 SQL + dataSourceId；保护访问策略与 Runtime Policy |
| SQL 编译执行 | `DataServiceSqlCompiler`、`DataServicePagination`、`DataServiceQueryExecutor`、`DataServiceInvoker` | 单条 SELECT、命名参数绑定、分页控制、最大行数、超时；通过统一 SQL 执行入口 |
| API Key / Consumer | `DataServiceApiKeyManager`、`DataServiceConsumerManager`、`DataServiceAuthorizer`、`ApiKeySecretGenerator` | `NONE`/`API_KEY`；Key 仅返回一次 raw secret；Consumer 授权多个 API；兼容旧 API-scoped Key |
| IP 访问控制 | `DataServiceIpAccessManager`、`DataServiceIpAccessAuthorizer`、`DataServiceClientIpResolver`、`IpNetwork` | API 级与 Consumer 级 `NONE/ALLOWLIST/DENYLIST`；可信代理解析；IP/CIDR 规范化；fail closed |
| 集群限流 | `DataServiceRateLimiter`、`DataServiceRateLimitRepositoryAdapter` | 基于 DB 的每 Key 每分钟固定窗口 CAS；跨实例共享；存储异常 fail closed |
| Runtime 保护 | `LocalDataServiceRuntime`、`DataServiceRuntimePolicyManager` | 节点本地缓存 + 熔断；持久化策略；持久化 generation 进入 cache namespace |
| 集群指标 | `DataServiceRuntimeMetricsRepository`、`DataServiceRuntimeSnapshot` | 原始日志 + 小时 rollup 聚合集群调用指标；本地 cache/circuit 单独标记 scope |
| 文档/OpenAPI | `DataServiceDocumentationManager`、`DataServiceDocumentationReader`、`DataServiceRequestParameterContract`、`OpenApiRenderer` | SQL 参数为事实来源；文档 schemaStale；OpenAPI 3.0.3 |
| 审计与观测 | `DataServiceInvocationRecorder`、`DataServiceAuditSanitizer`、`DataServiceCallLogReader`、`DataServiceOverviewReader` | 参数脱敏后落库；审计失败不影响调用结果；24h/7d/30d 概览、热点、近期失败 |
| 维护任务 | `DataServiceObservabilityMaintenance` | raw log 保留 30 天、hourly rollup 保留 365 天；每小时 rollup + delete 同事务；清理过期限流窗口 |
| 管理入口 | `DataServiceController`、`DataServiceAccessController`、`DataServiceConsumerController`、`DataServiceDocumentationController`、`DataServiceRuntimeController`、`DataServiceOverviewController`、`DataServicePublicationStateController` | 管理面 REST |
| 公网入口 | `DataServiceInvocationController` | `GET /api/v1/data-service/runtime/{servicePath}`；IP 策略 + `NONE`/`X-API-Key`；无 Project Header |

上游文档明确的不变量（作为迁移验收基线）：

- 只支持单条 `SELECT`；请求值绝不拼接到 SQL；
- raw API Key 不落库，原始 secret 只在 create/rotate 返回一次；日志只记前缀/名称/ID 快照；
- IP 策略必须先于 API Key hash 校验和限流执行；来源被拒绝返回 403；无法可信解析 IP 时 fail closed；
- 认证失败 401、限流 429、熔断 503；审计写入失败不能改变业务调用结果，也不能覆盖原始异常；
- 缓存 namespace 至少包含：API ID、来源 Revision、`runtime_generation`、影响执行的 settings/policy、
  compiled SQL、bindings 和分页控制；
- 原始调用日志与小时 rollup 的迁移/删除在同一个事务内完成，且单轮维护有上限；
- 管理面必须验证 Project 归属，公网调用面通过全局唯一 path 解析服务，不接受 Project Header。

---

## 3. 当前分支差异与适配决策

| 维度 | 上游 v0.1.0 | 当前分支 `commercial/2.0.2` | 本方案适配 |
| --- | --- | --- | --- |
| Java / Spring | Java 21 / Spring Boot 3.3 / `jakarta.*` / record | Java 8 / Spring Boot 2.7.x / `javax.*` / Lombok POJO | 全部改为 Java 8 兼容 POJO、Lombok、`javax.servlet`、`CompletableFuture` 无 `var`/`record`/`List.toList()` |
| 模块结构 | `yak-ops-business/yak-ops-business-data-service`，业务按 capability 包组织 | `yak-ops-modeling` 为独立业务模块先例；`yak-ops-api` 放 Controller；`yak-ops-dao` 放实体/DAO | 新建 `yak-ops-data-service-core` + `yak-ops-data-service-server`；实体/DAO 放 `yak-ops-dao`；管理 Controller 放 `yak-ops-api` |
| 数据源连接 | 通过 `SqlExecutionRuntime` | 无统一 `SqlExecutionRuntime`；已有 `DataSourceUtils` / `DataSourcePluginManager` / `DataSourceClientProvider` / `DataSourceProcessor` | Data Service 内实现 `DataServiceQueryExecutor`，复用现有 datasource plugin 工厂打开连接；不直接访问 `DataSourceDao` 以外的持久化实现 |
| 数据库 | Flyway 独立 namespace，`yak_ops_data_service_*`，`project_id` | 无 Flyway，三套基线 SQL（MySQL/PG/H2），`t_yak_ops_*`，`project_code` | 新增 `t_yak_ops_data_service_*` 表，Project 字段统一 `project_code BIGINT`；同步三套基线与增量迁移文档 |
| Project / 权限 | Yak Security Project Space ID + `@ProjectScope` + `@RequiresPermission` 细粒度 RBAC | DolphinScheduler 式 Project Code；`ProjectService.checkProjectAndAuthThrowException` / `checkHasProjectWritePermissionThrowException`；无 action 级 RBAC | 管理面使用 `projects/{projectCode}/data-service/...` 路径；读接口校验项目可见，写接口校验项目写权限；Table/DAO/Service 查询均强制带 `project_code` |
| 数据开发来源 | Data Development `DATA_SERVICE` Node + `DevelopmentDataServiceNodeSourceProvider` | 当前分支数据开发为工作流/任务定义模型，没有 Data Service Node / 不可变 Revision 模型 | V1 以服务自身直接编排 SQL 数据源为主（`source_type=MANUAL`）；保留 `DataServiceSourceProvider` SPI 和来源列，后续再接入 Provider |
| 统一异常 | `IllegalArgumentException` + `@ResponseStatus` 异常类直接映射 HTTP 状态 | `ApiExceptionHandler` 将 `IllegalArgumentException` 转为 `REQUEST_PARAMS_NOT_VALID_ERROR`，HTTP 200；独立模块不得反向依赖 API | core 定义领域异常（不含 Spring Web 注解）；API 边界统一转为现有 `Result`/`Status`；DataServiceServer 边界单独映射 400/401/403/404/429/503 |
| 响应包装 | `Result<T>` | `io.yak.ops.api.utils.Result<T>`（code=0 成功） | 管理接口复用 `Result<T>`；公网接口保持兼容 JSON envelope；不新建统一包装类 |
| 文档/认证 | Yak Security / springdoc | 现有 `BaseController`、`LoginHandlerInterceptor`、`@OperatorLog`、`UserDao`、`tenant` | 管理 Controller 沿用现有登录态、项目权限、审计；公网调用面不注册 API 的登录拦截器 |
| 前端 | umi/React 旧框架 `src/pages/data-service` | Vite + React + React Router + TanStack Query + Yak UI（`apps/web/app`、`apps/web/service`） | 按 `FRONTEND_RULES.md` 重建为 `app/data-service` + `service/data-service` 独立产品模块 |
| 部署 | 单体 boot 应用 | API/Master/Worker/Alert 独立发行目录与镜像；Standalone 单 JVM | 新增 `data-service-server` 独立发行目录/镜像/Compose 服务，Gateway 将公网 runtime 路由直连该进程 |

### 3.1 需要确认的关键决策

以下默认值已写入本方案，若产品/评审有不同要求再调整：

1. **V1 数据来源**：默认数据服务直接管理 SQL + 数据源（无需先建 Data Development Node）。
   如果要求完整复刻上游「在数据开发中创建 Data Service Node / Revision 后发布」，需要另行设计
   数据开发节点模型、草稿/轮次/发布工作流及 authoring 权限，工作量显著增加，建议作为 Phase 2 扩展。
2. **Standalone 进程模型**：生产发行与 Compose 中 `data-service-server` 始终独立进程；Standalone
   单 JVM 模式保持与 AlertServer 类似（嵌入同一 JVM 供本地/测试使用）。如果要求 Standalone
   也强制双进程，需要改 entrypoint 为进程监督（见 §7.5 可选任务）。
3. **PostgreSQL/H2 限流 CAS**：以 MyBatis Mapper XML + `databaseId` 方言或统一 `SELECT ... FOR UPDATE`
   事务实现；H2 用于 DAO 集成测试，不降低并发正确性要求。
4. **公网调用路径**：保留上游 `GET /api/v1/data-service/runtime/**` 语义，当前平台加 servlet
   context path `/yak-ops` 后对外为 `/yak-ops/api/v1/data-service/runtime/**`；是否额外暴露不带
   `/yak-ops` 前缀的别名由网关决定（默认不暴露）。

---

## 4. 总体架构设计

### 4.1 进程与平面拓扑

```text
Browser / UI
   │
   ▼
Gateway (Nginx)
   ├── /yak-ops/projects/**                      ──> api-server (12345)
   └── /yak-ops/api/v1/data-service/runtime/**   ──> data-service-server (12346)

api-server（管理面 / Control Plane）
   ├── DataService 管理 Controller
   ├── Project 权限校验、@OperatorLog 审计
   ├── 数据服务业务管理 Service（写定义、Key、Consumer、IP、Runtime Policy、Documentation）
   ├── 数据服务查询 Service（Overview、Logs）
   ├── 调用 DataServiceServer 内部 RPC（test / runtime status）
   └── 写入/读取业务数据库

data-service-server（数据面 / Public Invocation Plane + Background）
   ├── HTTP 公网调用边界 GET /yak-ops/api/v1/data-service/runtime/**
   ├── 可信代理客户端 IP 解析
   ├── IP 访问策略校验
   ├── NONE / API Key / Consumer 鉴权 + DB 共享限流
   ├── SQL 编译、节点本地缓存/熔断、JDBC 执行
   ├── 脱敏调用审计写入
   ├── 内部 Netty RPC：测试调用、Runtime Snapshot、可选失效通知
   ├── Registry 心跳（DATA_SERVICE_SERVER）
   └── 后台维护任务：日志 rollup/清理、过期限流窗口清理

共享存储
   ├── 业务数据库：服务定义、访问策略、文档、调用日志、rollup、限流窗口
   ├── t_yak_ops_datasource：读取已授权数据源连接参数
   └── Registry（JDBC/Etcd）：服务节点发现
```

关键约束：

- **公网调用流量不进入 api-server JVM**。即使 API 进程重启、GC 停顿或管理负载升高，已发布的
  数据服务调用仍由 data-service-server 独立处理；反之数据服务慢查询/熔断不会拖垮 API。
- 管理面始终先完成 Project 权限校验；公网调用面不读取、不信任 Yak Project Header。
- data-service-server 不加载 API 的登录拦截器、管理 Controller 和安全配置；它只加载自己需要的
  `DaoConfiguration`、`CommonConfiguration`、数据服务核心配置、Datasource Plugin、Registry、
  Actuator 和 Web 配置。

### 4.2 模块划分与依赖

```text
yak-ops-data-service/                 (新父模块)
├── yak-ops-data-service-core/        (业务核心，jar)
│   ├── api/dto, api/vo               # 管理面请求 DTO 与复杂响应 VO
│   ├── domain/                       # 聚合、值对象、枚举、领域异常
│   ├── access/                       # Key、Consumer、IP/CIDR、限流、授权器
│   ├── execution/                    # SQL 编译、Invoker、QueryExecutor、审计脱敏/记录
│   ├── runtime/                      # Local cache/circuit、政策管理、指标投影
│   ├── documentation/                # 文档合并、指纹、OpenAPI 渲染
│   ├── observability/                # 日志读取、概览、维护服务
│   ├── publication/                  # 来源 SPI/Registry（为 Phase 2 保留）
│   ├── service/ + service/impl/      # 管理面业务 Service 接口/实现（extends BaseServiceImpl）
│   └── config/                       # DataServiceCoreConfiguration
└── yak-ops-data-service-server/      (独立进程，可部署模块)
    ├── DataServiceServer.java        # Spring Boot 启动类（对齐 AlertServer 模式）
    ├── controller/v1/               # DataServiceInvocationController（公网调用）
    ├── rpc/                         # DataServiceRpcServer + IDataServiceRuntimeOperator 实现
    ├── registry/                    # DataServiceHeartbeatTask / RegistryClient 使用
    ├── maintenance/                 # 维护任务触发
    ├── config/                      # Web/Jetty/Actuator/Logback/异常映射配置
    └── resources/application.yaml, logback-spring.xml

yak-ops-extract/yak-ops-extract-data-service/
    └── IDataServiceRuntimeOperator + request/response POJO（RPC 契约，供 API 与 Server 共用）

yak-ops-dao/
    ├── entity/DataService*PO.java
    ├── mapper/DataService*Mapper.java + XML（复杂 SQL / 统计 / CAS）
    └── repository/dataservice/DataService*Dao.java + impl/

yak-ops-api/
    ├── controller/dataservice/DataService*Controller.java  # 管理面 Controller
    ├── dto/dataservice / vo/dataservice（如果 API 层需要包装；优先复用 core VO）
    ├── audit/enums/AuditType.java / operator/impl/DataServiceAuditOperatorImpl.java
    └── exceptions/Status.java（按需增加数据服务状态码）
```

依赖方向（禁止反向）：

```text
api ──> data-service-core ──> dao ──> common
 │           │                 │
 │           └──────────────> datasource-api
 └──> extract-data-service ──> extract-base

data-service-server ──> data-service-core
                   ──> dao / common / registry / extract-data-service
                   ──> datasource-api + datasource plugins (runtime)
                   ──> api（仅复用 Result/BaseController/Status 等 Web 基础类，不扫描 API 配置/Controller）
```

说明：`yak-ops-modeling` 已确立「独立业务模块不依赖 `yak-ops-api`」的先例。`data-service-core`
严格不依赖 API；`data-service-server` 作为部署宿主，为复用现有 `Result<T>` / `BaseController` /
`Status` 可依赖 API jar，但启动类只做自己的组件扫描与配置导入，避免重复定义响应包装类或把 API
的登录/安全配置带入数据面。若评审不接受该宿主依赖，可在后续把最小公共 Web 原语下沉 common，
本期不额外引入公共分层。

### 4.3 管理面与调用面边界

```text
Management Plane（api-server）
  URL:  /yak-ops/projects/{projectCode}/data-service/**
  认证: 现有 LoginHandlerInterceptor（用户会话/token）
  授权: ProjectService 项目成员/写权限校验 + 资源父级 project_code 校验
  审计: @OperatorLog 记录数据服务定义/访问/文档/Runtime 管理操作

Invocation Plane（data-service-server）
  URL:  /yak-ops/api/v1/data-service/runtime/**
  认证: 不依赖用户登录和 Project Header
  授权: 全局 path -> Definition -> IP Policy -> Consumer/API Key（NONE/API_KEY）-> 共享限流
  审计: 每次调用写入调用日志（脱敏参数；失败也记录；审计失败不影响响应）
```

所有管理面 DAO 查询都必须包含 `project_code` 条件；按 ID 读取/修改子资源（Key、IP 规则、
Documentation、Consumer grant）时，必须通过父 API 或父 Consumer 的 `project_code` 验证归属，
禁止只凭子资源 ID 跨项目操作。

---

## 5. 数据模型设计

### 5.1 表清单（统一 `t_yak_ops_data_service_` 前缀）

1. `t_yak_ops_data_service_api`：服务定义与发布快照
2. `t_yak_ops_data_service_api_key`：API Key（含 Consumer Key 与旧 API-scoped Key）
3. `t_yak_ops_data_service_documentation`：文档契约元数据
4. `t_yak_ops_data_service_call_log`：原始调用日志
5. `t_yak_ops_data_service_rate_window`：集群共享分钟限流窗口
6. `t_yak_ops_data_service_call_log_hourly`：小时级调用 rollup
7. `t_yak_ops_data_service_ip_access_policy`：API 级 IP 访问模式
8. `t_yak_ops_data_service_ip_access_rule`：API 级 IP/CIDR 规则
9. `t_yak_ops_data_service_consumer`：调用方
10. `t_yak_ops_data_service_consumer_api_grant`：调用方-API 授权
11. `t_yak_ops_data_service_consumer_ip_access_policy`：调用方 IP 访问模式
12. `t_yak_ops_data_service_consumer_ip_access_rule`：调用方 IP/CIDR 规则

### 5.2 主要字段与约束

#### `t_yak_ops_data_service_api`

| 字段 | 类型（语义） | 说明 |
| --- | --- | --- |
| `id` | BIGINT PK AUTO_INCREMENT / PG BIGSERIAL / H2 IDENTITY | 稳定服务身份 |
| `project_code` | BIGINT NOT NULL | 所属项目，创建后不变 |
| `name` | VARCHAR(128) NOT NULL | 服务名称 |
| `path` | VARCHAR(255) NOT NULL | 全局唯一路径，规范化后以 `/` 开头 |
| `data_source_id` | BIGINT/INT NOT NULL | 对应 `t_yak_ops_datasource.id`，必须属于同一 project |
| `sql_text` | LONGTEXT / TEXT NOT NULL | 单条只读 SELECT，支持 `:name` 命名参数 |
| `max_rows` | INT NOT NULL DEFAULT 1000 | 1~10000 |
| `timeout_seconds` | INT NOT NULL DEFAULT 30 | 1~3600 |
| `pagination_enabled` | TINYINT/BOOLEAN NOT NULL DEFAULT 0 | 是否开启分页控制参数 |
| `enabled` | TINYINT/BOOLEAN NOT NULL DEFAULT 0 | 是否可调用 |
| `auth_mode` | VARCHAR(16) NOT NULL DEFAULT 'NONE' | `NONE` / `API_KEY` |
| `cache_enabled` | TINYINT/BOOLEAN NOT NULL DEFAULT 0 | 本机结果缓存开关 |
| `cache_ttl_seconds` | INT NOT NULL DEFAULT 60 | 1~3600 |
| `cache_max_entries` | INT NOT NULL DEFAULT 200 | 1~5000 |
| `circuit_breaker_enabled` | TINYINT/BOOLEAN NOT NULL DEFAULT 0 | 本机熔断开关 |
| `circuit_failure_threshold` | INT NOT NULL DEFAULT 5 | 1~20 |
| `circuit_recovery_seconds` | INT NOT NULL DEFAULT 30 | 1~300 |
| `runtime_generation` | BIGINT NOT NULL DEFAULT 1 | 单调递增的在线代际 |
| `description` | VARCHAR(500) | 说明 |
| `source_type` / `source_ref` / `source_revision_id` / `source_revision_no` | 可空 | V1 仅存 `MANUAL`/空；保留供 Provider 扩展 |
| `create_time` / `update_time` | DATETIME(3) / TIMESTAMP(3) | 创建/更新时间 |

索引/约束：

- `UNIQUE (path)`：公网 URL 无 Project 前缀，path 必须跨 Project 全局唯一；
- `INDEX (project_code, update_time, id)`、`INDEX (project_code, enabled)`、`INDEX (data_source_id)`；
- `UNIQUE (source_type, source_ref)`（Provider 来源唯一；Manual 行可为空，避免误约束）；
- 不使用 MySQL 显式 `COLLATE` 覆盖库默认值（与当前数据质量表保持一致，避免跨表比较 collation 冲突）。

#### `t_yak_ops_data_service_api_key`

`id`、`api_id`（可空，兼容旧 API-scoped Key）、`consumer_id`（可空）、`name`、
`key_prefix`（可识别前缀）、`key_hash`（SHA-256，唯一）、`enabled`、`rate_limit_per_minute`
（1~100000）、`expires_at`、`last_used_at`、`create_time`、`update_time`。
索引：`UNIQUE(key_hash)`、`(api_id)`、`(consumer_id, enabled)`、`(expires_at)`。
**不保存 raw secret**。

#### `t_yak_ops_data_service_documentation`

`api_id` PK、`sql_hash`（SQL 指纹）、`parameter_schema_json`、`response_schema_json`、`update_time`。

#### `t_yak_ops_data_service_call_log`

`id`、`project_code`（调用时从 Definition 快照）、`api_id`、`service_name`、`service_path`、
`caller_type`（`PUBLIC`/`API_KEY`/`CONSOLE`/`LEGACY`）、`api_key_id`、`api_key_name`、
`api_key_prefix`、`params_json`（脱敏后，≤4000 字符）、`success`、`duration_ms`、`row_count`、
`error_message`（≤1000）、`create_time`。
索引：`(api_id, create_time, id)`、`(project_code, create_time, id)`、
`(project_code, api_id, create_time, id)`、`(success, create_time, id)`、`(create_time)`。
历史日志不因 API 改名/删除/Key 轮换重写，Project 归属通过 `project_code` 快照保留。

#### `t_yak_ops_data_service_rate_window`

`api_key_id`、`window_minute`（epoch 分钟）、`request_count`、`update_time`；
主键 `(api_key_id, window_minute)`，索引 `(window_minute)`。

#### `t_yak_ops_data_service_call_log_hourly`

主键 `(project_code, api_id, bucket_hour)`，快照字段 + `total_calls`、`success_calls`、
`failure_calls`、`total_duration_ms`、`total_rows`、`first_call_at`、`last_call_at`、
`last_success_at`、`last_failure_at`、`update_time`；索引 `(project_code, bucket_hour)`、
`(project_code, api_id, bucket_hour)`。

#### IP 访问策略与规则

- API 级：`ip_access_policy(api_id PK, mode, update_time)`、
  `ip_access_rule(id, api_id, rule_type, network_cidr, description, enabled, expires_at, create_time, update_time)`；
  `UNIQUE(api_id, rule_type, network_cidr)`，索引 `(api_id, rule_type, enabled, expires_at)`。
- Consumer 级：同结构，`consumer_id` 替代 `api_id`。
- `mode`：`NONE` / `ALLOWLIST` / `DENYLIST`；`rule_type`：`ALLOWLIST` / `DENYLIST`；
  保存前用 `IpNetwork` 规范化网络地址（IPv4/IPv6 CIDR 清零主机位、规范格式）。

#### Consumer 与授权

- `t_yak_ops_data_service_consumer`：`id`、`project_code`、`name`、`description`、
  `access_scope`（`ALL`/`SELECTED`）、`enabled`、`default_rate_limit_per_minute`、
  `create_time`、`update_time`；`UNIQUE(project_code, name)`。
- `t_yak_ops_data_service_consumer_api_grant`：`consumer_id`、`api_id`、`create_time`；
  `UNIQUE(consumer_id, api_id)`。

### 5.3 初始化 SQL 与迁移

- 修改 `yak-ops-dao/src/main/resources/sql/yak-ops_mysql.sql`、
  `yak-ops-postgresql.sql`、`yak-ops_h2.sql`，在基线末尾追加上述 12 张表（三库字段类型/自增语法适配）。
- 当前分支无 Flyway，`YakOpsManager` 只支持空库初始化和版本校验；不修改已有 `schema_version` 逻辑，
  不新增 Flyway 依赖。
- 新增 `docs/data-service/migration.md`，提供 MySQL / PostgreSQL / H2 的增量建表 SQL、存量
  环境升级说明（参考 `docs/data-quality/*-migration.md` 格式）。
- `SchemaDao` 可按当前项目既有做法增加数据服务表检查方法（`validateDataServiceSchema`），但注意
  存量 2.0.0 库未执行增量前不应被启动校验硬阻断；若要在启动时强校验，需同时提供明确的升级入口
  或版本策略，实施前与评审确认。
- DAO 测试沿用 `BaseDaoTest` + H2（`MODE=MySQL`）加载更新后的 H2 基线，覆盖全部数据服务表。

### 5.4 实体、Mapper、DAO 约定

- 实体放 `yak-ops-dao/src/main/java/io/yak/ops/dao/entity`，命名 `DataServiceApiPO` 等，使用
  `@TableName` + Lombok `@Data`；符合 `AGENTS.md` 第 23 条。
- Mapper 放 `io/yak/ops/dao/mapper`，继承 MyBatis-Plus `BaseMapper`；复杂查询、聚合、统计、
  `INSERT ... SELECT` rollup、限流 CAS 放对应 `*Mapper.xml`。
- DAO 接口放 `io/yak/ops/dao/repository/dataservice`，实现放 `repository/impl/dataservice`；
  优先继承 `BaseDao`；每个数据服务 DAO 明确接收 `projectCode` 进行管理面查询；公网按 path/key
  的全局查询单独命名（如 `queryByRuntimePath`、`queryKeyByHash`），避免被管理面复用成跨项目通道。
- 限流 CAS：参考上游 `DataServiceRateLimitRepositoryAdapter` 的「查计数 → 条件 UPDATE
  `WHERE request_count = ?` → 冲突重试」逻辑，使用 Mapper/DAO 实现；插入冲突异常按当前 DB
  dialect 处理（可用 `DatabaseIdProvider` 区分 MySQL/PostgreSQL/H2 的插入语句）。
- 统计查询（Overview/rollup/runtime metrics）优先单条 SQL 聚合，避免 Service 中循环查库；
  分页统计使用 MyBatis-Plus `Page` / `IPage`。

---

## 6. 核心功能详细设计

### 6.1 定义与生命周期（管理面）

#### 6.1.1 创建 / 修改（V1 直接 SQL 编排）

请求示例（复杂请求使用 DTO）：

```json
{
  "name": "订单查询",
  "path": "/order/query",
  "dataSourceId": 12,
  "sql": "select id, status from orders where tenant_id = :tenantId limit 100",
  "maxRows": 1000,
  "timeoutSeconds": 30,
  "paginationEnabled": false,
  "enabled": true,
  "description": "按租户查询订单"
}
```

校验规则（Service 层，与上游一致）：

- `name` 非空，长度 ≤128；`path` 自动补前导 `/`、合并重复 `/`、去尾部 `/`，仅允许
  `[A-Za-z0-9._~/-]+`，长度 ≤255，且全局唯一；
- `dataSourceId` 必须存在且 `t_yak_ops_datasource.project_code == projectCode`（禁止引用其它项目数据源）；
- `sql` 必须通过单条 SELECT 校验和命名参数校验；开启 `paginationEnabled` 时 SQL 中不能使用
  `pageNum`、`pageSize`、`returnTotalNum` 作为命名参数；
- `maxRows` 1~10000；`timeoutSeconds` 1~3600；
- 失败抛 `IllegalArgumentException`（core 层不依赖 API `Status`），由 API 边界转换为
  `Status.REQUEST_PARAMS_NOT_VALID_ERROR`；未找到/越权资源也统一按项目归属校验拒绝。

生命周期：

- 创建时 `runtime_generation = 1`，默认 `authMode = NONE`，默认 Runtime Policy
  `cacheEnabled=false, cacheTtlSeconds=60, cacheMaxEntries=200, circuitBreakerEnabled=true,
  failureThreshold=5, recoverySeconds=30`（与上游一致）；
- 修改设置 / SQL / dataSourceId / 启停 / authMode / Runtime Policy 时推进
  `runtime_generation`（单调 +1，Long.MAX_VALUE 回绕到 1 与上游一致或拒绝；建议按上游逻辑）；
- 修改不改变 `projectCode`，不重置 API Key、Consumer 授权、IP 策略、Runtime Policy；
- 启用/停用只影响可调用性，不改变已保存 SQL/数据源快照；
- 删除为事务操作：级联删除 API-scoped keys、IP policy/rules、documentation、consumer grants
  （Consumer 本身保留），调用日志作为历史 evidence 保留；删除后公网按 path 查找立即 404/不存在。
- 重命名/修改 path：全局唯一校验；旧 path 不再解析；`runtime_generation` 推进，旧缓存 namespace
  失效（即使本地缓存尚未清理也不会命中）。

#### 6.1.2 发布来源扩展（SPI，为后续保留）

- 保留上游 `DataServiceSourceProvider` 概念：`sourceType()`、`managesServiceDefinition()`、
  `list(pageNo,pageSize,keyword)`、`resolve(sourceRef)`，以及 `SourceDescriptor` / `ResolvedSource` /
  `SourceContract` 等 POJO（Java 8）。
- 保留管理接口形态（`GET /sources`、`GET /publication/state`、`POST /publish`、
  `POST /{id}/republish`），在无 Provider 时返回明确的业务错误；V1 不实现 Data Development
  Node Provider；若后续接入，Provider 只能由上游 authoring context 调用，服务端解析 SQL 与数据源，
  客户端不能直接覆盖 SQL/dataSourceId；重新发布保留 API ID、Project、访问策略与 Runtime Policy。
- V1 的直接 SQL 编排在内部等价于 `sourceType=MANUAL` 的服务定义快照；不伪造上游 `sourceRevision`
  语义。

### 6.2 SQL 编译、分页与执行

#### 6.2.1 `DataServiceSqlCompiler`

迁移上游实现到 Java 8：

- 使用 JSQLParser 验证 SQL 是**单条 SELECT**（`CCJSqlParserUtil.parseStatements`；当前分支
  MyBatis-Plus 传递依赖已有 jsqlparser，实施时在 `yak-ops-bom` 显式锁定兼容版本，例如 4.4）；
- 命名参数解析：状态机跳过单引号/双引号/反引号字符串、`--` 行注释、`/* */` 块注释、
  PostgreSQL 类型转换 `::`；只识别 `:` 后接字母/下划线的参数，生成有序参数名列表；
- 绑定：复用 `spring-jdbc` 的 `NamedParameterUtils.parseSqlStatement` +
  `MapSqlParameterSource` + `buildValueArray` 生成 JDBC `?` SQL 与绑定值（不拼接请求值）；
- 缺少 SQL 声明的命名参数时抛 `IllegalArgumentException("缺少请求参数：xxx")`；
- 多传的参数忽略（但分页控制参数不参与绑定）；SQL 校验失败返回参数错误。

#### 6.2.2 `DataServicePagination`

- 仅当 `paginationEnabled=true` 时生效；
- `pageNum` 默认 1，`pageSize` 默认 20，必须为正整数；`pageSize <= maxRows`；
- `returnTotalNum` 默认 true，接受 `true/false/1/0`；
- `pageNum/pageSize/returnTotalNum` 不进 SQL bindings；开启分页时这些名字不能被 SQL 使用；
- 分页控制值进入缓存 key，避免跨页串数据；
- `DataServiceQueryExecutor` 根据分页控制调整 fetchRows：
  - `returnTotalNum=true`：最多取 `maxRows`，内存分页切片并返回 `totalNum = allRows.size()`；
  - `returnTotalNum=false`：fetchRows 至少为 `offset + pageSize`（不超过 maxRows），切片后
    `totalNum = null`；
  - 不返回 total 时，`truncated` 表示服务端是否因 maxRows 截断。
- 响应结构：

```json
{
  "columns": ["id", "status"],
  "rows": [{"id": 1, "status": "PAID"}],
  "truncated": false,
  "rowCount": 1,
  "durationMs": 12,
  "totalNum": 1,
  "pageNum": 1,
  "pageSize": 20
}
```

#### 6.2.3 `DataServiceQueryExecutor`

- 当前分支没有上游 `SqlExecutionRuntime`；在 core 中实现 executor，复用：
  - `DataSourceDao.queryByIdAndProjectCode`（管理面和 Runtime 都需校验服务定义引用的数据源归属）
  - `DataSourceUtils.buildConnectionParams(dbType, connectionParams)` / `DataSourceProcessor`
  - `DataSourceClientProvider.getAdHocConnection`（或 `getPooledConnection`，需评估连接池复用；默认与
    SQL Task 一致使用 ad-hoc 连接，保证长连接生命周期不残留）
- 执行步骤：
  1. 根据 `dataSourceId + projectCode` 读取 `DataSource`，不存在则失败；
  2. 获取 JDBC `Connection`，设置 `timeoutSeconds`（`Statement.setQueryTimeout` / 连接/读取超时）；
  3. PreparedStatement 绑定参数（由 compiler 产出）并执行 `executeQuery()`；
  4. 非 ResultSet 视为错误（"数据服务仅允许返回 SELECT 查询结果"）；
  5. 读取最多 `fetchRows` 行，数据库无类型 `Object` 转为可 JSON 序列化值（`Timestamp`/`Date`/
     `BigDecimal`/`byte[]` 等按现有 JSON 配置序列化，注意时区 UTC 约定）；
  6. 返回 `DataServiceQueryResponse`，记录耗时；
  7. 统一关闭 ResultSet/Statement/Connection（try-with-resources）。
- 错误处理：数据源/连接/SQL 执行异常向上传递为调用失败；审计层不得覆盖原始异常。
- 公共入口不暴露给其它模块任意执行 SQL；只提供 `execute(definition, compiled, pagination)`。

### 6.3 访问控制

调用链固定顺序（与上游 Stage 3 一致）：

```text
resolve client IP (trusted proxy aware)
  -> API-level IP policy (NONE/ALLOWLIST/DENYLIST)
  -> definition enabled check（可在此前后顺序中明确为：先查定义并检查 enabled，再 IP 策略）
  -> consumer grant presence check?
       yes -> consumer API Key auth (key hash -> consumer enabled -> grant -> key enabled/expiry
             -> consumer IP policy -> rate limit -> lastUsedAt)
       no  -> authMode NONE ? public : legacy API key auth (+ rate limit)
  -> SQL compile / pagination validation
  -> node-local cache/circuit -> JDBC execute
  -> best-effort sanitized audit
```

#### 6.3.1 IP/CIDR 策略

- 迁移 `IpNetwork` 纯算法类（Java 8，不依赖第三方）；
- `DataServiceClientIpResolver`：
  - 配置 `yak.data-service.access.trusted-proxies`（逗号分隔 IPv4/IPv6 CIDR），默认空；
  - 默认直接使用 `request.getRemoteAddr()`，完全忽略 `X-Forwarded-For` / `X-Real-IP`；
  - 仅当直连对端命中 trusted proxies 时才解析转发头；XFF 从右向左穿过可信代理，遇到第一个
    非可信 Hop 即停止；格式非法/超过 32 hops 回退到直连对端；
  - IPv6 方括号/zone id/规范化处理与上游一致；
- `DataServiceIpAccessAuthorizer`（API 级）与 `DataServiceConsumerIpAccessAuthorizer`（Consumer 级）：
  - `NONE` 放行；
  - `ALLOWLIST` 只允许命中 enabled 且未过期的白名单规则；没有有效规则时拒绝所有外部请求；
  - `DENYLIST` 命中任一 enabled 且未过期规则时拒绝，否则放行；
  - 策略激活后无法可信解析 client IP 时 fail closed，返回 403；
  - 判定先于 API Key hash 查询和共享限流，拒绝的请求不消耗配额查询；
  - 规则过期时间必须晚于当前时间，相同 scope/type/规范化 CIDR 不能重复；
  - API 级和 Consumer 级策略独立存储；API 级先执行，Consumer 级在凭证识别后执行。

#### 6.3.2 API Key 与 Consumer

- Key 生成：`yak_ds_` 前缀 + 32 字节安全随机 Base64URL 值；返回一次 `secret`，持久化
  `key_prefix`（前 16 字符）与 SHA-256 `key_hash`；`ApiKeyView` 永不返回 secret；
- 旧 API-scoped Key（`api_id` 非空，`consumer_id` 为空）与 Consumer Key（`consumer_id` 非空）
  兼容：
  - 若该 API 存在任意 Consumer grant（`consumerRepository.hasConfiguredAccess`），进入
    Consumer 鉴权模式（缺 Key/无效/Consumer 禁用/未授权当前 API 均 401）；
  - 否则遵循 API 的 `authMode`：`NONE` 公共访问；`API_KEY` 走旧 API-scoped Key；
  - 旧 API-scoped Key 即使该 API 已启用 Consumer 模式，仍可访问其原 API（按上游兼容语义）；
- Key 生命周期：
  - `API_KEY` 模式切换前必须至少有一个有效 Key（enabled 且未过期）；
  - 最后一个有效 Key 不能被 disable/delete（旧 API-scoped 管理接口）；
  - rotate 替换 hash/prefix 并使共享限流窗口失效；
  - disable/delete 使窗口失效；成功授权更新 `lastUsedAt`；
  - 名称 ≤128；限流 1~100000；过期时间必须晚于当前时间；
- Consumer 生命周期：
  - 同一 Project 内名称唯一；`ALL`（全部 API）或 `SELECTED`（指定 API IDs）；
  - 更新授权/创建 grant 时，如果涉及 API 仍为 `NONE`，自动将其 `authMode` 置为 `API_KEY`，
    避免取消 grant 时意外把服务暴露为公开；删除 Consumer 前也要确保受保护 API 不会退化为公开；
  - 删除 Consumer 级联删除其 Key、IP 规则/策略、grant；
  - Consumer 视图包含 API 数、Key 数/有效 Key 数、IP 模式/规则数、默认限流等（按上游 VO 适配）；
- 管理接口返回的 Key 信息只包含 prefix/ID/name/时间等，不包含 hash 和 secret。

#### 6.3.3 集群共享限流

- `t_yak_ops_data_service_rate_window` 以 `(api_key_id, window_minute)` 为 PK；
- `DataServiceRateLimiter.acquire(key)`：
  1. 读取当前窗口计数；不存在则尝试插入 `request_count=1`（并发插入冲突则重读重试）；
  2. 若 `current >= rateLimitPerMinute` → 抛 `DataServiceRateLimitException`（公网边界 429）；
  3. CAS：`UPDATE ... SET request_count = request_count + 1 WHERE api_key_id=? AND
     window_minute=? AND request_count=?`；更新 0 行则重试；最多有界重试（如 32 次），
     超过后 fail closed（抛限流/系统异常，公网按 429/503 策略处理；上游抛 `IllegalStateException`，
     建议映射 503 或 500 并记录内部告警，方案默认 429 仅针对超限、协调异常 503 fail closed）；
  4. 协调存储异常（DB 不可用）必须 fail closed，绝不静默放行；
- `invalidate(keyId)` 在 Key rotate/disable/delete、Consumer 删除时删除该 Key 的所有窗口；
- 过期窗口只由维护任务清理（`window_minute < currentMinute - 2`），调用热路径不扫描清理。

### 6.4 Runtime：缓存与熔断

#### 6.4.1 本地 Runtime 状态

- `LocalDataServiceRuntime` 保持节点本地（不持久化），按 `apiId` 维护：
  - 结果缓存（推荐复用现有 Guava `CacheBuilder`，避免 Java 8 兼容风险；规格：`maximumSize`
    = cacheMaxEntries，`expireAfterWrite` = cacheTtlSeconds）；
  - 熔断状态（连续失败达到 `failureThreshold` 打开，`recoverySeconds` 后半开探测，同一时刻只允许
    一个半开探测；成功关闭，失败重新打开）；
  - 本地计数：cache hits、circuit rejected、调用成功/失败、耗时样本（P95 bounded sample 256）。
- Runtime Policy 变更时重建/清空该 apiId 的本地 cache/circuit（policy shape 变化或 management
  调用显式 invalidate；同时 cache key 已带 namespace，跨节点正确性由 DB generation 保证）；
- 缓存关闭时仍走熔断保护（若开启）；
- 熔断打开时抛 `DataServiceCircuitOpenException`，公网边界返回 HTTP 503；
- 节点本地指标仅供 Runtime status 的本地部分展示，不伪装为集群状态。

#### 6.4.2 Cache key

Cache key 使用 SHA-256 哈希（或拼接后作为 cache key），namespace 必须包含：

```text
apiId
sourceType/sourceRef（V1 为 MANUAL/空也可）
sourceRevisionId/sourceRevisionNo
runtimeGeneration（持久化单调值）
maxRows
paginationEnabled
cacheEnabled/cacheTtlSeconds/cacheMaxEntries
compiledSql
bindings（含类型 + 值，区分 null）
分页控制（pageNum/pageSize/returnTotalNum）
```

因此其它节点即使没有收到主动失效，也不会在新代际命中旧结果；旧条目等待 TTL/LRU 回收。
不把 IP policy / API Key 放入 cache namespace（它们不改变查询结果，只决定是否准入）。

#### 6.4.3 Runtime 指标与状态

`DataServiceRuntimeSnapshot`（适配为 POJO，字段与上游一致）：

- 持久化指标（集群 evidence）：`totalCalls`、`successCalls`、`failureCalls`、`successRate`、
  `averageDurationMs`、`p95DurationMs`（最近 raw 日志有界样本）、`lastSuccessAt`、
  `lastFailureAt`；
- 节点本地指标：`cacheEntries`、`cacheHits`、`cacheHitRate`、`circuitState`、`circuitOpenUntil`、
  `circuitRejected`；
- `metricsScope = "CLUSTER_INVOCATION_LOCAL_RESILIENCE"` 明确两层 evidence 的差异；
- 指标计算来源：raw call log（近期）+ hourly rollup（较早）+ 当前节点 local state；
  时间窗口/样本大小固定上限，避免全表扫描。

### 6.5 文档与 OpenAPI

- `DataServiceDocumentation` 持久化 `sql_hash`、参数文档、响应字段文档；
- 当前 SQL 参数名是参数契约唯一事实来源：
  - `DataServiceRequestParameterContract` 解析 SQL 命名参数 + 分页系统参数（开启分页时）；
  - 文档中不存在的参数自动使用安全默认（type=STRING，required=true），SQL 已删除的参数从当前文档
    视图中消失；
  - 响应字段由用户显式维护（不从单次结果自动永久推断）；
  - 参数/响应类型必须来自 allowlist（`STRING/INTEGER/NUMBER/BOOLEAN/DATE/DATETIME/OBJECT`；
    参数类型不含 OBJECT，与上游一致），非法类型报参数错误；
- `schemaStale`：保存文档时的 SQL 指纹（SHA-256）与当前 SQL 不一致则为 true；
- `ApiDocumentation` 返回 name/runtimePath/authMode/description/documented/schemaStale/parameters/
  responseFields/updateTime；
- `OpenApiRenderer` 输出 OpenAPI 3.0.3：包含 runtime path、GET 操作、分页/参数、`X-API-Key`
  security scheme（API_KEY 模式）、响应 envelope、401/403/429/503 描述；`schemaStale` 时响应字段
  声明策略与上游一致（不输出过期 response fields）。

### 6.6 调用审计、脱敏、日志与概览

#### 6.6.1 审计记录

- `DataServiceInvocationRecorder` 同步尽力写入调用日志：
  - 参数先经 `DataServiceAuditSanitizer` 脱敏，再 JSON 序列化并截断 ≤4000 字符；
  - 脱敏规则保持上游：password/passwd/pwd/secret/token/authorization/apiKey/accessKey/credential
    → `[REDACTED]`；mobile/phone/tel 保留前3后4；idCard/identity/身份证 保留前6后4；
    email/mail 保留首字符+域名；其他字段受长度限制；
  - `error_message` 截断 ≤1000；
  - 调用成功/失败、鉴权失败（401/429/403）都要记录（失败时 `rowCount=0`，参数可能为空/脱敏）；
  - **fail-isolated**：Recorder 任何异常只记内部 warning（不输出 raw API key/参数），不得把已经
    成功的查询变成失败，也不得覆盖原始 SQL/鉴权/IP/限流异常；
  - 记录 callerType、API Key ID/name/prefix 快照；raw secret 和 hash 永不进入日志。
- 管理面查看日志/概览时按 `project_code` 过滤；API 详情日志按 `apiId + projectCode` 双条件查询，
  禁止加载全部日志后前端过滤。

#### 6.6.2 概览

`DataServiceOverviewReader` 支持 `range=24h|7d|30d`：

- 统计 API 总数、运行/停用数、总调用/成功/失败、成功率、平均耗时、总返回行数；
- 趋势桶：24h=小时桶×24、7d=6小时桶×28、30d=天桶×30（与上游一致，标签格式按当前 UI 语言/时区呈现）；
- 热点 API Top 8（调用数、成功率、平均耗时）；
- 近期失败 Top 8（call log 失败记录：id/apiId/serviceName/servicePath/duration/error/time）；
- 类型使用当前平台时间类型（`LocalDateTime`/`Date`，JSON 格式沿用全局 Jackson 配置）；
- 存储查询需只查当前 Project 的证据（raw + rollup union/聚合，注意 24h/7d 可能同时跨 raw 与
  rollup 边界，不能丢/双算，上游 window 设计一致）。

#### 6.6.3 维护任务与生命周期

- 默认配置（可通过 `application.yaml` / 环境变量覆盖）：
  - `yak.data-service.observability.raw-retention-days=30`
  - `yak.data-service.observability.rollup-retention-days=365`
  - `yak.data-service.observability.max-hourly-buckets-per-run=168`
  - `yak.data-service.observability.maintenance-cron=0 20 3 * * *`
- 维护流程：
  1. 只处理已结束、且结束时间早于 raw retention 边界的完整小时；
  2. 每小时在一个 DB 事务内执行：`INSERT ... SELECT` 聚合 raw → `call_log_hourly`，再删除该小时
     raw 行；任一步失败整体回滚；
  3. 每轮最多处理 `max-hourly-buckets-per-run` 个小时桶，限制事务/单轮时长；
  4. 清理超过 rollup retention 的 hourly 行；
  5. 清理 `window_minute < currentMinute - 2` 的过期限流窗口；
  6. 维护失败保留 raw，下一轮重试；记录汇总日志。
- **多实例部署**：维护任务由 data-service-server 执行；若启动多个实例，必须保证同一小时只有一个
  实例执行 rollup（否则可能双算）。实现优先使用现有 Registry 分布式锁（`registryClient.getLock`）
  或 DB 行锁/单飞标志；未抢到锁的实例跳过本轮。Standalone 单实例也走相同逻辑。
- 调度方式：遵循现有 server 模式使用 `BaseDaemonThread` / 定时线程（避免引入新的调度框架）；
  或使用 server 配置的 `@Scheduled` + `@EnableScheduling`（只在一个配置类开启，避免与现有 Quartz
  调度器冲突；当前仓库未使用 `@Scheduled`，建议使用 `BaseDaemonThread` 与 AlertServer 一致）。

### 6.7 管理面 Service 与事务

按 `AGENTS.md` 第 16–19 条实现：

- 每个业务能力定义 `Service` 接口 + `Impl`，`Impl` 继承 `io.yak.ops.common.service.BaseServiceImpl`；
- 业务校验、事务、聚合变更全部在 Service/Manager 层，Controller 只做参数接收、基础校验（分页参数
  `BaseController.checkPageParams`）、权限校验和调用 Service；
- 跨表写入使用 `@Transactional(rollbackFor = Exception.class)`：
  - 创建/更新定义 + 文档同步；
  - 删除 API + Key/IP/Documentation/Grant 清理；
  - 创建/更新 Consumer 授权同时将受影响 API 切换为 `API_KEY`；
  - 创建/更新 Key 与限流窗口失效；
  - 维护任务 rollup + delete 同事务（由维护服务调用 DAO，事务边界明确）；
- 管理服务入参尽量只传 `projectCode` / `actor` / 基础值；不把 API `User`/`ProjectService` 带入 core
  （保持 core 不依赖 API）；API Controller 负责调用 `ProjectService` 和审计注解；
- 读侧返回复杂 VO：响应视图如 `DataServiceApiVO`、`ApiKeyVO`、`ConsumerVO`、
  `IpAccessPolicyVO`、`RuntimeSnapshotVO`、`ApiDocumentationVO`、`InvocationRecordVO`、
  `OverviewVO` 等属于明确复杂结构，放 core `api/vo`；简单返回（Boolean、String、单个值）直接用
  `Boolean`/`String` 或 `Map`，避免为单字段创建 VO。

---

## 7. 独立进程与部署设计（重点）

### 7.1 `DataServiceServer` 启动与配置

参照 `AlertServer` 模式（独立进程、独立端口、独立日志），新增：

```java
@SpringBootApplication(scanBasePackages = {
        "io.yak.ops.dataservice.server",
        "io.yak.ops.dataservice.core"
})
@Import({
        CommonConfiguration.class,
        DaoConfiguration.class,
        RegistryConfiguration.class,
        DataServiceCoreConfiguration.class,
        DataServiceServerConfiguration.class
})
public class DataServiceServer {
    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler(DefaultUncaughtExceptionHandler.getInstance());
        SpringApplication.run(DataServiceServer.class, args);
    }
    ...
}
```

启动时：

- `DataSourcePluginManager.loadDataSourcePlugin()`（加载数据源插件，与 API/Worker 一致）；
- 启动内部 RPC Server（Netty，端口 `data-service.rpc-port`，默认 `50062`）；
- 启动 Registry 心跳（`RegistryNodeType.DATA_SERVICE_SERVER`）；
- 启动维护线程（rollup/retention/window 清理）；
- `@PostConstruct` 打印配置（端口、RPC 端口、trusted proxies、维护配置等），`@PreDestroy` 优雅停止线程/RPC；
- 不启动 Quartz/Master/Worker/Alert，不加载 API 登录拦截器、API 安全配置、管理面 Controller。

`application.yaml` 关键配置：

```yaml
spring:
  application:
    name: data-service-server
  profiles:
    active: ${DATABASE:mysql}
  jackson:
    time-zone: UTC
    date-format: "yyyy-MM-dd HH:mm:ss"
  datasource:
    driver-class-name: com.mysql.cj.jdbc.Driver
    url: ${DB_URL:...}
    username: ${DB_USERNAME:...}
    password: ${DB_PASSWORD:...}
    hikari:
      connection-test-query: select 1
      pool-name: YakOpsDataService
      maximum-pool-size: ${DATA_SERVICE_DB_POOL_SIZE:20}

mybatis-plus:
  mapper-locations: classpath*:io/yak/ops/dao/mapper/*Mapper.xml
  type-aliases-package: io.yak.ops.dao.entity
  configuration:
    cache-enabled: false
    call-setters-on-nulls: true
    map-underscore-to-camel-case: true
    jdbc-type-for-null: NULL

server:
  port: ${DATA_SERVICE_SERVER_PORT:12346}
  servlet:
    context-path: /yak-ops/
  jetty:
    accesslog:
      enabled: true
      custom-format: '%{client}a - %u %t "%r" %s %O %{ms}Tms'

management:
  endpoints:
    web:
      exposure:
        include: health,metrics,prometheus
  endpoint:
    health:
      enabled: true
      show-details: always
  health:
    db:
      enabled: true
    defaults:
      enabled: false

registry:
  type: ${REGISTRY_TYPE:jdbc}
  ...

data-service:
  rpc-port: ${DATA_SERVICE_RPC_PORT:50062}
  access:
    trusted-proxies: ${YAK_DATA_SERVICE_TRUSTED_PROXIES:}
  observability:
    raw-retention-days: ${DATA_SERVICE_RAW_RETENTION_DAYS:30}
    rollup-retention-days: ${DATA_SERVICE_ROLLUP_RETENTION_DAYS:365}
    max-hourly-buckets-per-run: ${DATA_SERVICE_MAX_HOURLY_BUCKETS_PER_RUN:168}
```

> 注意：`trusted-proxies` 默认必须为空（不信任 XFF）。启用 Nginx Gateway 后，直连对端是网关容器
> IP，需要把部署网络 CIDR 配入 `YAK_DATA_SERVICE_TRUSTED_PROXIES`，否则所有公网请求的 client IP
> 都会被识别为网关 IP，IP 白名单会失效/误封。

### 7.2 内部 RPC 契约与调用

在 `yak-ops-extract/yak-ops-extract-data-service` 中定义（Java 8 POJO + Lombok）：

```java
@RpcService
public interface IDataServiceRuntimeOperator {
    @RpcMethod
    DataServiceRuntimeStatusResponse runtimeStatus(DataServiceRuntimeRequest request);

    @RpcMethod
    DataServiceQueryResultResponse test(DataServiceTestRequest request);
}
```

- 请求/响应包含 `apiId`、`projectCode`、参数 Map、结果列/行/耗时/分页等；使用 `@Data` 无参构造
  以便 JSON 序列化；
- API 侧：`DataServiceRuntimeClient`（在 `yak-ops-api` 或 core API 适配层）通过
  `RegistryClient.getServerList(RegistryNodeType.DATA_SERVICE_SERVER)` 获取一个节点地址，使用
  `Clients.withService(IDataServiceRuntimeOperator.class).withHost(...)` 调用；无可用节点时抛
  `ServiceException`（新增/复用 Status，例如 `DATA_SERVICE_SERVER_NOT_EXIST`）；
- Server 侧：`DataServiceRuntimeOperatorImpl` 实现接口，内部调用 core 的 `DataServiceInvoker` /
  `RuntimePolicyManager`；
- 测试调用（`/test`）在 Server 执行：使用 `CONSOLE` caller，绕过公网 IP/API Key 校验（但走同一
  SQL 编译/执行/缓存/熔断/审计逻辑），确保与管理面 `test` 语义一致；
- Runtime 状态查询由 Server 计算完整 snapshot（DB cluster metrics + 当前节点 local state）；
  多实例时选择一个节点即可，返回 `metricsScope` 说明本地部分；
- 管理变更后的本地 cache/circuit 失效：由于 cache key 已包含持久化 `runtime_generation`，跨节点
  无需强一致失效；API 侧可在更新后 best-effort 调 `invalidate`（可选，不是正确性前提）；
- Registry 扩展：
  - `RegistryNodeType` 新增 `DATA_SERVICE_SERVER("DataServiceServer", "/nodes/data-service-server")`；
  - `RegistryClient` 构造时确保该路径存在，`getServerList` 解析新增 `DataServiceServerHeartBeat`
    （可复用 `BaseHeartBeat`，必要时新增模型类）；
  - Server 侧实现 `DataServiceHeartbeatTask`（参考 `AlertHeartbeatTask`），持久化 ephemeral 心跳，
    写入 host/port/RPC 端口/负载指标/ServerStatus。

### 7.3 公网 HTTP 接口与异常映射

`DataServiceInvocationController`（在 `yak-ops-data-service-server`）：

```java
@RestController
@RequestMapping("/api/v1/data-service")
public class DataServiceInvocationController {
    // 使用 /** 匹配多级 servicePath；从 request URI 中提取并规范化
    @GetMapping("/runtime/**")
    public Result<DataServiceQueryResponse> invoke(
            HttpServletRequest request,
            @RequestHeader(value = "X-API-Key", required = false) String apiKey,
            @RequestParam Map<String, String> parameters) {
        String servicePath = extractRuntimePath(request);
        String clientIp = clientIpResolver.resolve(request);
        return Result.success(invoker.invoke(servicePath, parameters, apiKey, clientIp));
    }
}
```

- Spring Boot 2.7 + `ANT_PATH_MATCHER` 下 `@GetMapping("/runtime/**")` 可匹配多级路径，需注意从
  `request.getRequestURI()` 中去掉 contextPath 和 `/api/v1/data-service/runtime` 前缀并规范化
  （与上游 `{*servicePath}` 行为一致）；
- 成功响应保持 `Result` envelope（`code=0,msg,data={columns,rows,truncated,rowCount,durationMs,
  totalNum,pageNum,pageSize}`，分页字段在未启用分页时可为 null）；
- 异常映射（公网边界专用 Handler，不依赖 API 的 `ApiExceptionHandler` 的 200 语义）：
  | 场景 | HTTP 状态 | envelope.code / msg |
  | --- | --- | --- |
  | 缺少/无效 API Key、Consumer 禁用/未授权 | 401 | 401 / 具体提示 |
  | IP 策略拒绝、无法可信解析 IP | 403 | 403 / 具体提示 |
  | 每秒/每分钟限流超过 | 429 | 429 / 具体提示 |
  | 熔断打开 | 503 | 503 / 具体提示 |
  | 共享限流存储不可用等协调存储 fail closed | 503 | 503 / 服务暂不可用（不泄露密钥/参数） |
  | 参数缺失/分页非法/SQL 参数错误 | 400 | 10001 或 400 / 消息 |
  | 服务不存在/未启用/path 无效 | 404 | 404 / 消息 |
  | 数据源执行失败等 | 500 | 500 / 原始错误摘要（不泄露敏感信息） |
- body 内容沿用现有 `Result` 字段（`code/msg/data`）；服务端用 `ResponseEntity<Result<...>>`
  或异常 Handler 直接返回对应 HTTP status；
- 公网边界不添加 `@OperatorLog`，也不做用户项目权限校验；调用记录进 `call_log`。

### 7.4 管理面 Controller（`yak-ops-api`）

约定：

- 路径前缀：`projects/{projectCode}/data-service`（适配当前 Project Code 模型）；
- Controller 继承 `BaseController`，使用 `@RequestAttribute(Constants.SESSION_USER) User loginUser`、
  `@PathVariable long projectCode`、`@RequestParam`/`@PathVariable` 接收简单参数；复杂请求用
  `@RequestBody` DTO；返回 `Result<T>`；
- 读：`projectService.checkProjectAndAuthThrowException(loginUser, projectCode, null)`；
- 写：`projectService.checkHasProjectWritePermissionThrowException(loginUser, projectCode)`；
- 每个写接口加 `@OperatorLog(auditType = ...)`；新增 `AuditModelType.DATA_SERVICE`（归属
  `PROJECT`）、`AuditType.DATA_SERVICE_*`（CREATE/UPDATE/DELETE/ENABLE/DISABLE/ACCESS_*/RUNTIME_*/
  DOCUMENTATION_UPDATE），并新增 `DataServiceAuditOperatorImpl`（按 apiId 解析服务名）；
- 分页列表使用 `pageNo`/`pageSize` + `checkPageParams` + `PageInfo<T>`（如 API 列表、调用日志、
  限流/规则列表需要分页时；数据量小的简单下拉/概览统计可返回 List，但接口语义保持清晰）；
- 对子资源 ID（keyId/ruleId/consumerId）必须通过父 API/Consumer 的 `projectCode` 验证归属，禁止
  仅按 keyId 查询后修改。

管理接口清单（路径均相对于 `/projects/{projectCode}/data-service`）：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `` | 服务列表（支持 `keyword`、`enabled`、`authMode`；可选分页 `PageInfo`） |
| POST | `` | 创建服务（直接 SQL 编排：name/path/dataSourceId/sql/maxRows/timeout/paginationEnabled/enabled/description） |
| GET | `/{id}` | 服务详情（含 parameterNames、runtimePath、source 信息） |
| PUT | `/{id}` | 更新服务设置/SQL/数据源（复杂 DTO） |
| DELETE | `/{id}` | 删除服务并级联清理子资源 |
| PUT | `/{id}/enabled` | 启用/停用（`@RequestParam boolean enabled`） |
| POST | `/{id}/republish` | 预留/Provider 重新发布（V1 无 Provider 时明确报错或不暴露） |
| GET | `/{id}/documentation` | 查询文档投影 |
| PUT | `/{id}/documentation` | 保存文档配置 |
| GET | `/{id}/openapi` | 获取 OpenAPI JSON |
| GET | `/access-overview` | 访问控制总览（API 级 Key/IP/鉴权状态） |
| PUT | `/{id}/auth-mode` | 设置鉴权模式（`@RequestParam String mode`） |
| GET/POST | `/{id}/keys` | Key 列表 / 创建 Key（返回一次 raw secret） |
| PUT/DELETE | `/{id}/keys/{keyId}` | 更新 / 删除旧 API-scoped Key |
| PUT | `/{id}/keys/{keyId}/enabled` | 启停 Key |
| POST | `/{id}/keys/{keyId}/rotate` | 轮换 Key（返回一次新 secret） |
| GET | `/{id}/ip-access` | 查询 IP 策略与规则 |
| PUT | `/{id}/ip-access/mode` | 设置 `NONE/ALLOWLIST/DENYLIST` |
| POST/PUT/DELETE | `/{id}/ip-access/rules[/{ruleId}]` | IP/CIDR 规则 CRUD |
| GET | `/consumers` / `/consumers/{consumerId}` | 调用方列表/详情 |
| POST/PUT/DELETE | `/consumers[/{consumerId}]` | 调用方创建/更新/删除 |
| PUT | `/consumers/{consumerId}/access` | 更新 `accessScope`/`apiIds` |
| GET/POST | `/consumers/{consumerId}/keys` | 调用方 Key 列表/创建 |
| PUT/DELETE | `/consumers/{consumerId}/keys/{keyId}` | 更新/删除 |
| PUT | `/consumers/{consumerId}/keys/{keyId}/enabled` | 启停 |
| POST | `/consumers/{consumerId}/keys/{keyId}/rotate` | 轮换 |
| GET | `/consumers/{consumerId}/ip-access` | 查询调用方 IP 策略 |
| PUT | `/consumers/{consumerId}/ip-access/mode` | 设置调用方 IP 模式 |
| POST/PUT/DELETE | `/consumers/{consumerId}/ip-access/rules[/{ruleId}]` | 调用方 IP 规则 CRUD |
| GET | `/{id}/runtime` | Runtime 状态（经内部 RPC 到 DataServiceServer） |
| PUT | `/{id}/runtime` | 更新 Runtime Policy（写 DB，返回状态；失效由 generation 保证） |
| POST | `/{id}/test` | 管理面测试调用（经内部 RPC 到 DataServiceServer，带审计） |
| GET | `/logs/recent` | 最近调用记录（当前 Project，需要时可分页） |
| GET | `/{id}/logs` | 指定服务最近调用记录（`limit`，服务端按 apiId+projectCode 有界查询） |
| GET | `/overview` | 运行概览（`range=24h|7d|30d`） |
| GET | `/sources`、`/publication/state`、`/publish` | 来源 Provider 扩展接口（Phase 2；V1 返回未配置 Provider 错误） |

> 与上游接口的差异仅在于前缀从 `/api/v1/data-service` 调整为
> `/projects/{projectCode}/data-service` 并采用当前分支的登录态/项目权限；子路径、参数名、
> 语义保持一致。公网调用路径保留 `/api/v1/data-service/runtime/**`。

### 7.5 打包、发行与部署改造

需要同步修改的构建/脚本文件：

1. **Maven**
   - 根 `pom.xml`：新增 `<module>yak-ops-data-service</module>`（或父模块内部聚合）；注册
     `yak-ops-data-service-core`、`yak-ops-data-service-server` 的 dependencyManagement；
   - `yak-ops-bom/pom.xml`：必要时显式管理 jsqlparser 等版本；确认 `spring-jdbc`、Guava 等已有；
   - `yak-ops-extract/pom.xml`：新增 `yak-ops-extract-data-service` 子模块；
   - `yak-ops-api/pom.xml`：依赖 `yak-ops-data-service-core` 与 `yak-ops-extract-data-service`；
   - `yak-ops-data-service-server/pom.xml`：依赖 core、dao、common、registry-all、
     datasource-api/datasource-all(runtime)、extract-base/extract-data-service、spring-boot-starter-web
     + jetty（与 API 一致）、actuator-authentication、日志/监控依赖；配置 assembly 生成独立
     `target/distribution`（conf/libs，复用 `yak-ops-dist/src/main/assembly/server.xml`）；
   - `yak-ops-standalone-server/pom.xml`：加入 `yak-ops-data-service-server`（runtime）和
     `yak-ops-data-service-core`，使 standalone 单 JVM 可提供管理面和公网调用路径。

2. **生产发行 `yak-ops-dist`**
   - `yak-ops-dist/pom.xml`：添加 `yak-ops-data-service-server` runtime 依赖；
   - `yak-ops-dist/src/main/assembly/yak-ops-dist.xml`：
     - 增加 `data-service-server/` 目录（取 server target/distribution）；
     - 增加 `data-service-server/conf/common.properties` 等共享配置（如现有服务所需）；
     - 增加 `data-service-server/bin/` 服务脚本（复用 `src/main/bin/service`）；
   - `yak-ops-dist/src/main/bin/service/service-env.sh`：
     ```bash
     data-service|data-service-server)
       SERVICE_NAME="data-service-server"
       SERVICE_MAIN_CLASS="io.yak.ops.dataservice.server.DataServiceServer"
       SERVICE_SERVER_PORT="12346"
       SERVICE_HEALTH_PATH="/yak-ops/actuator/health"
       ;;
     ```
     增加 `DATA_SERVICE_JAVA_OPTS` 默认值（如 `-Xms512m -Xmx2g`）；
   - `start-all.sh` / `stop-all.sh` / `status-all.sh`：加入 `data-service-server`（停止顺序可放在
     api-server 之后/之前，保证独立；启动先于或与 api 并行均可）；
   - `deploy/production/verify-production-packaging.sh`：
     - `SERVICE_ARTIFACTS` 增加 `[data-service]="yak-ops-data-service-server"`；
     - 检查 `data-service-server/conf/application.yaml`、`logback-spring.xml`、`bin/run.sh`、
       `libs/yak-ops-data-service-server-*.jar`；
     - 检查 libs 不含 CDC 插件依赖（沿用 FORBIDDEN_PATTERNS）；
     - 检查 `conf/yak-ops_env.sh` 共享配置。
   - `deploy/production/Dockerfile`：`EXPOSE` 增加 `12346 50062`（保留原有端口）。
   - `build-production.sh`：说明文字/脚本无需按模块名改循环（`yak-ops-dist -am` 自动编译），
     确认构建 ui 与 verify；如有硬编码服务列表需更新。
   - `build-production-images.sh`：循环服务列表增加 `data-service`：
     `for service in api master worker alert data-service; do ...`；
   - `deploy/production/compose.yaml`：
     - 新增 `data-service` service：
       - image `${IMAGE_PREFIX:-weifuwan}/yak-ops-data-service:${IMAGE_TAG:-2.0.2}`；
       - env：`YAK_OPS_SERVICE: data-service`，`SERVER_PORT: "12346"`，`DATA_SERVICE_RPC_PORT: "50062"`，
         `DATA_SERVICE_JAVA_OPTS`、公共 DB/Registry 环境；
       - `expose: ["12346", "50062"]`（不发布宿主机端口；仅 gateway 访问 12346）；
       - healthcheck `curl --fail http://127.0.0.1:12346/yak-ops/actuator/health`；
       - `restart: unless-stopped`、`extra_hosts`、共享 network；
     - `gateway` 依赖/路由：nginx 配置增加：
       ```nginx
       location ^~ /yak-ops/api/v1/data-service/runtime/ {
           set $data_service_upstream data-service:12346;
           proxy_pass http://$data_service_upstream;
           proxy_http_version 1.1;
           proxy_set_header Host $http_host;
           proxy_set_header Connection "";
           proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
           proxy_set_header X-Real-IP $remote_addr;
           proxy_set_header X-Forwarded-Proto $scheme;
           proxy_read_timeout 600s;
           proxy_send_timeout 600s;
       }
       ```
       注意该 location 必须在 `location /` 之前；同时设置 `YAK_DATA_SERVICE_TRUSTED_PROXIES` 为
       compose 网络 CIDR（与部署网络匹配）或在 `.env.example` 说明；若不配置 trusted proxies，
       IP 策略会把来源识别为网关 IP（见 §7.1 注意）。
     - `.env.example`：增加 `DATA_SERVICE_JAVA_OPTS`、`DATA_SERVICE_DB_POOL_SIZE`、
       `YAK_DATA_SERVICE_TRUSTED_PROXIES`、`DATA_SERVICE_RPC_PORT`（可选）；
   - `deploy/production/README.md`：更新服务数量/目录树/端口/公网调用地址/升级说明；
   - `deploy/production/nginx.conf.template`：同上 gateway 路由；
   - `deploy/production/conf/yak-ops_env.sh` 如需默认变量补齐（可选）。

3. **Standalone 部署**
   - `yak-ops-standalone-server/pom.xml` 增加 data-service-server runtime 依赖；
   - `yak-ops-standalone-server/src/main/resources/application.yaml` 增加 `data-service.rpc-port`
     （例如 `${DATA_SERVICE_RPC_PORT:50062}`）、`data-service.access.trusted-proxies`、
     observability 配置；`server.port` 仍为 `12345`，公网 runtime 路径由 standalone 的 Jetty 处理；
   - `src/main/conf/yak-ops_env.sh` 增加 `DATA_SERVICE_RPC_PORT` 等默认值；
   - standalone 无需新增 gateway 路由（同一端口/context）；
   - 若需要严格进程隔离（单独 JVM 启动 `data-service-server`），Phase 3 可选：在 standalone
     distribution 中增加 `data-service-server` 启动脚本并调整 entrypoint/healthcheck/supervisor；
     **默认 Standalone 保持单 JVM 集成模式（与 AlertServer 一致），生产发行/Compose 强制独立进程。**

4. **日志与监控**
   - `data-service-server/src/main/resources/logback-spring.xml` 参照 API/Alert 日志格式，输出
     `${LOG_BASE}/yak-ops-data-service.log`，支持 Docker STDOUT；
   - Actuator health 暴露 `/yak-ops/actuator/health`（生产 compose healthcheck；
     `service-env.sh` 使用该路径）；
   - 复用 `yak-ops-actuator-authentication`（如 alert/api 配置需要）。

### 7.6 进程隔离验证方式

实现后必须验证：

1. 同时启动 `api-server` 与 `data-service-server`，确认两个独立 PID、各自端口（12345 / 12346）、
   各自日志文件和 /actuator/health；
2. 仅停止 api-server 后，通过 Gateway 访问已启用数据服务的
   `/yak-ops/api/v1/data-service/runtime/...` 仍可成功调用（公网调用不依赖 API 进程）；
3. 对数据服务制造慢查询/熔断/连接失败，确认 api-server 健康检查与其它 API 请求不受影响；
4. 管理面修改数据服务（路径、SQL、启停、Key、策略）后，公网调用在下一个请求立即反映新定义
   （基于 DB 读取 + `runtime_generation`，不依赖进程内旧缓存主动失效）；
5. 多实例启动两个 data-service-server（或模拟）验证共享限流窗口、维护任务单飞/日志 rollup 正确。

---

## 8. 前端方案

遵循 `yak-ops-ui/FRONTEND_RULES.md` 与当前 `apps/web` 结构，新增独立「数据服务」产品模块。

### 8.1 导航与路由

- `app/layout/navigation.ts`：
  - 新增 `DATA_SERVICE_PRODUCT_LABEL = "数据服务"`、`DATA_SERVICE_NAVIGATION`；
  - `GLOBAL_PRODUCT_MENU` / `ALL_PRODUCT_GROUPS` 增加数据服务产品项与快捷入口；
  - 导航项：
    - API 集市 `/data-service`（默认）
    - API 调用 `/data-service/access`
    - API 调试 `/data-service/debug`
    - 运行概览 `/data-service/overview`
    - 调用记录 `/data-service/logs`
- `app/router/AppRouter.tsx`：
  - `AUTHENTICATED_PATHS` 增加 `/data-service` 及前缀判断；
  - 新增 `AppLayout productLabel="数据服务" productPath="/data-service" navigation={DATA_SERVICE_NAVIGATION}`
    路由组：
    - `/data-service`（API 集市）
    - `/data-service/api/new`、`/data-service/api/:id/edit`（V1 直接 SQL 编排创建/编辑）
    - `/data-service/api/:id`（API 详情）
    - `/data-service/access`（API 调用：Consumer + Key + IP）
    - `/data-service/debug`（API 调试）
    - `/data-service/overview`（运行概览）
    - `/data-service/logs`（调用记录）
- `app/layout/document-title.ts`：增加 `/data-service/**` 标题；
- `yak-ops-api` 的 `SpaFallbackFilter.SPA_ROUTE_PREFIXES` 增加 `/data-service`（确保刷新深链返回
  SPA）。生产由 API 服务提供 UI 静态资源；Gateway 默认 `/` 路由到 API，不受 runtime 路由影响。

### 8.2 页面与交互

1. **API 集市 `/data-service`**
   - 搜索/筛选（名称、path、状态、鉴权模式）；
   - API 卡片/列表：名称、path、runtimePath 复制、状态、来源类型、鉴权模式、最近调用/成功率、
     更新时间；
   - 新建 API 入口、编辑/删除/启停操作（按权限）；
   - 点击进入 API 详情。
2. **创建/编辑 API `/data-service/api/new|:id/edit`**
   - 基本信息（name/path/description/enabled）；
   - 数据源选择：复用 `service/datasource` 项目内数据源列表；
   - SQL 编辑器：Monaco SQL 编辑器（复用当前项目 SQL 编辑能力/样式，遵守不跨 feature 深引规则，
     必要时把通用编辑器适配放在 yak-ui 或本 feature 内）；
   - 参数提示：从 SQL 提取参数名预览（可调用后端详情或前端轻量提示）；分页开关、maxRows、
     timeout、分页控制参数不可与 SQL 参数冲突提示；
   - 保存/取消；保存后进入详情；错误在 Field/Alert 就近展示，不隐藏失败。
3. **API 详情 `/data-service/api/:id`**
   - 顶部：名称、path、runtimePath（复制）、状态、启停、编辑/删除；
   - 分区/Tab：
     - 概览：配置摘要（数据源、SQL 只读高亮、参数列表、最大行数、超时、分页）；
     - 文档：参数文档编辑、响应字段编辑、`schemaStale` 提示、OpenAPI 预览/复制；
     - 访问控制：authMode、API Key 列表/创建/轮换（弹窗仅展示一次 secret，可复制）、
       IP 策略与规则（API 级）；
     - Runtime：策略表单（缓存/熔断）、Runtime 状态（cluster/local 指标、scope 标识）、手动测试入口；
     - 最近调用：按 apiId 有界读取的日志列表。
   - 使用 TanStack Query，`queryKeys` 包含 `userId + workspaceId + apiId`；变更后 invalidate
     相关 queries，不维护页面级重复缓存。
4. **API 调用 `/data-service/access`**
   - 调用方（Consumer）列表/详情/创建/编辑/删除；
   - 调用方 API 授权范围（全部 / 指定 API 多选）；
   - 调用方 Key 列表/创建/轮换（只展示一次 secret）、限流设置、过期时间；
   - 调用方 IP 策略/规则 CRUD；
   - 可保留 Legacy API-scoped Key 的兼容入口（或与 API 详情 Key 面板共用能力）。
5. **API 调试 `/data-service/debug`**
   - 选择已启用 API（列表/搜索）；根据参数契约动态生成参数输入表单（分页控制参数单独分组）；
   - 发起测试调用，展示 columns/rows/truncated/rowCount/durationMs/错误信息；
   - 展示 runtimePath 与 curl/OpenAPI 辅助信息（保持文案简洁，遵循 UI Copy Minimalism）；
   - 测试调用走管理面 `/test` 经 RPC 到 DataServiceServer。
6. **运行概览 `/data-service/overview`**
   - 时间范围 24h/7d/30d（URL 同步 `range`）；
   - 指标卡：API 总数/运行中/停用、总调用/成功/失败、成功率、平均耗时、总返回行数；
   - 趋势图（复用现有 ECharts/图表模式）、热点 API 表、近期失败列表（可跳转 API 详情/日志）。
7. **调用记录 `/data-service/logs`**
   - 当前 Project 调用日志列表/筛选（API、成功/失败、时间、调用方类型/Key 前缀）；
   - 展示脱敏参数、耗时、行数、错误；提供刷新；分页使用服务端 `PageInfo`（如果接口支持）。

### 8.3 前端服务层

- 新增 `apps/web/service/data-service/`：
  - `index.ts`（或按 api/access/consumer/overview 分文件，参考 `service/data-sync`/`quality` 的拆分）；
  - `types.ts`：与后端 VO/DTO 对应的 TS 类型（`DataServiceApi`、`DataServiceKey`、`Consumer`、
    `IpAccessPolicy`、`RuntimeStatus`、`Documentation`、`Overview`、`QueryResult` 等）；
  - 统一使用 `YAK_OPS_API_PREFIX` + `/projects/${projectCode}/data-service` 与
    `requireActiveProjectCode()`（workspace 作用域）；
  - 使用 `HttpUtils`（getData/postData/putData/deleteData）；不解析 HTTP envelope 细节；
  - 公网 runtimePath 的展示只作为字符串拼接（`/yak-ops/api/v1/data-service/runtime${path}`），
    前端调试调用走管理面 `/test`，不直接依赖公网 API Key 流程；外部调用方独立使用 runtime URL。
- 文件规模遵循规则：页面超过 400 行考虑拆分；不要用超大 `usePageModel` 收纳全部逻辑；
  表单默认值/校验/提交由表单拥有；loading/empty/error 由最近数据消费组件渲染；轮询（如概览/
  日志）在卸载/隐藏/状态变化时停止。

---

## 9. 权限、安全与不变量

1. **Project 隔离**：所有管理面读取、更新、删除、Key/IP/文档/Runtime/日志/概览查询都必须带
   `project_code`；子资源通过父资源归属校验；不允许仅凭 ID 越权。
2. **公网调用不信任 Project Header**：DataServiceServer 不读取 Project Header，通过全局唯一 path
   解析 Definition 后取 `project_code` 快照用于审计；path 跨 Project 全局唯一。
3. **SQL 安全**：只允许单条 SELECT；参数全部走 JDBC 命名绑定；禁止把请求值拼接进 SQL；分页控制
   参数不能作为 SQL 参数；数据源必须属于项目；不执行 DML/DDL/多语句。
4. **凭证安全**：raw API Key 只返回一次；DB/日志/响应/toString 不出现 raw secret/hash；日志记录
   仅 prefix/name/ID 快照；管理接口不会返回数据源连接密码；错误消息不泄露 SQL 参数值与凭证。
5. **IP 边界**：默认不信任 XFF/X-Real-IP；只有 trusted-proxies 命中时才解析；策略激活且无法解析
   IP 时 fail closed；IP 判定先于 Key 查询与限流。
6. **稳定性隔离**：公网数据面仅运行于 DataServiceServer；API 进程不做用户 SQL 执行；审计写入
   fail-isolated；Runtime cache/circuit 为节点本地；熔断/执行失败不反压管理面。
7. **一致性与事务**：管理面多表写入事务；删除级联；rollup+delete 同事务；共享限流 CAS；
   `runtime_generation` 单调递增并在每次在线行为变更时推进。
8. **审计合规**：管理面写操作使用 `@OperatorLog`；调用日志脱敏在序列化/截断/落库之前完成；
   `project_code` 快照不可变；调用日志保留期限与维护可配置。
9. **代码规范**：Controller 继承 `BaseController`、不直接调用 DAO/SQL；Service 接口 + Impl
   （继承 `BaseServiceImpl`）；DAO 接口 + Impl（继承 `BaseDao`）；实体放 `yak-ops-dao/entity`；
   跨模块业务异常不反向依赖 API；Spotless 格式化；无 MVP/临时兼容逻辑/无意义包装类。

---

## 10. 测试与验收计划

### 10.1 后端单元测试

- **SQL 编译**：单条 SELECT 校验（拒绝多语句/非 SELECT）；字符串/注释/引号内的 `:` 不识别为参数；
  `::` 类型转换不误识别；缺失参数报错；命名参数绑定正确；分页控制参数冲突校验。
- **访问控制**：
  - `IpNetwork` IPv4/IPv6/CIDR 规范化、边界/非法输入；
  - `DataServiceClientIpResolver` 默认忽略 XFF、可信代理链从右向左解析、伪造前置地址不生效、
    非法 XFF 回退直连；
  - IP authorizer NONE/ALLOWLIST/DENYLIST、空 ALLOWLIST fail closed、过期规则忽略、无法解析 IP 403；
  - API Key 生成/哈希/前缀、Consumer 模式与 legacy 兼容、禁用/过期/未授权 401；
  - 集群限流 CAS（并发线程/多线程模拟）、限流窗口失效、存储异常 fail closed。
- **执行与 Runtime**：
  - 分页参数、maxRows 截断、returnTotalNum true/false；
  - cache key namespace 包含 generation/source/settings/SQL/bindings/分页；
  - 缓存命中/过期/策略变化失效；熔断阈值/恢复/半开探测/503；审计失败不影响成功/原始异常；
  - 指标聚合 p95 边界、runtime snapshot 区分 cluster/local。
- **文档**：参数契约合并、默认参数、schemaStale、类型 allowlist、OpenAPI 输出结构。
- **观测维护**：raw→rollup+delete 同事务回滚、时间边界、最大桶数限制、rollup/rate window 过期清理；
  多实例抢锁只执行一次。
- **管理 Service/Controller**：Project 权限、路由/参数校验、级联删除、Path 全局唯一、更新保留策略、
  Key/Consumer/Access 边界；Mockito 单测风格与 `DataQuality*ServiceImplTest` 一致。

### 10.2 DAO 集成测试（H2）

- 扩展 `yak-ops-dao` 的 H2 基线验证全部新表、索引/主键约束、唯一约束；
- `DataService*Dao` CRUD + `project_code` 过滤 + path 全局查询 + 日志/overview 聚合 + rollup +
   rate window CAS；
- Mapper XML 针对 H2 可运行；MySQL/PostgreSQL 的关键方言 SQL（upsert/INSERT SELECT/分页/时间函数）
  需通过 SQL 审阅或容器测试（如 repo 测试环境可用 Docker/Testcontainers，按现有 CI 条件执行）。

### 10.3 构建与进程验收

- `./mvnw ... -pl yak-ops-data-service-core,yak-ops-data-service-server,yak-ops-api,yak-ops-dao ... test`
  （具体模块按实际 reactor 调整）；执行 Spotless；
- 执行 `./build-production.sh`（或本地构建对应发行）、`verify-production-packaging.sh`；
- Docker Compose 启动 API + DataServiceServer + Gateway + MySQL，验证：
  - 公网 runtime URL 调用（NONE 与 API_KEY、IP 白名单/黑名单、限流 429、熔断 503）；
  - 停止 api-server 后 runtime 调用仍成功（隔离验收）；
  - `/actuator/health` 与日志；
  - 管理面测试接口、Runtime 状态、日志/概览；
  - 更新定义后新请求立即使用新 SQL/generation；
  - 多实例（两个 data-service-server）共享限流与维护任务只执行一次。

### 10.4 前端验收

- `cd yak-ops-ui && npm run format:check && npm run typecheck && npm run build`；
- 手工验证：创建/编辑/启停/删除 API；Key 创建只显示一次 secret；Consumer 授权/Key/IP；
  API 详情文档/OpenAPI；Debug 测试；Overview/Logs；workspace 切换后数据隔离；错误状态与权限提示；
- 验证列表/详情 loading/empty/error、表单校验、URL 状态（分页/筛选/range）、键盘/焦点与响应式。

---

## 11. 分阶段实施计划

### Phase 0 — 基线与数据层

1. 新增数据服务表到 MySQL/PostgreSQL/H2 基线 SQL；补 `docs/data-service/migration.md`；
2. 在 `yak-ops-dao` 增加实体、Mapper/XML、DAO 接口/实现；
3. H2 DAO 集成测试通过；确认表名/索引/PK/唯一约束符合 `AGENTS.md`；
4. 确认依赖版本（jsqlparser、spring-jdbc、Guava；Java 8 兼容）。

### Phase 1 — 核心业务与访问控制（core）

1. 新建 `yak-ops-data-service-core`，迁移/改写领域模型（Definition/Settings/Snapshot/RuntimePolicy/
   Consumer/Key/IP/Access/Documentation/InvocationRecord/Response）；
2. 管理服务：定义 CRUD/启停/路径校验/数据源归属校验；Key/Consumer/IP 策略与规则管理；
   Documentation 管理与 OpenAPI 渲染；
3. SQL compiler、pagination、query executor、authorizer、client IP resolver、IP network、
   secret generator、rate limiter（DB CAS）；
4. Runtime cache/circuit + metrics；审计 sanitizer/recorder；overview/log readers；维护服务；
5. 单元测试覆盖（访问控制、缓存、限流、脱敏、SQL 编译、文档、rollup）。

### Phase 2 — 内部 RPC、独立进程与部署

1. 新增 `yak-ops-extract-data-service` RPC 契约；
2. 新增 `yak-ops-data-service-server`：启动类、公网 invocation controller、异常映射、
   RPC 服务、Registry 心跳、维护线程、配置/日志；
3. `yak-ops-api` 管理 Controller/权限/审计接入；RPC 客户端（test/runtime status）；
4. 更新 `yak-ops-dist` 打包、`service-env.sh`、start/stop/status 脚本、生产 Compose/Nginx、
   `build-production*.sh`、verify 脚本、Standalone 依赖与配置；
5. 进程隔离与部署验收（§7.6、§10.3）。

### Phase 3 — 前端与文档

1. `service/data-service` 类型与服务；
2. `app/data-service` 页面与组件（集市、详情/编辑、API 调用、调试、概览、日志）；
3. 导航/路由/文档标题/SPA 回退/产品菜单；
4. 前端构建/类型检查/手工验收；
5. 更新 `deploy/production/README.md`、`deploy/standalone/README.md`、`UPSTREAM-CHANGES.md`（新增差异条目），
   按需补充用户使用文档。

### Phase 4（可选/后续）— 上游 Provider 集成

1. 在数据开发模型引入 Data Service Node / 不可变 Revision 后，实现
   `DevelopmentDataServiceNodeSourceProvider`（或 SQL 任务来源 Provider）；
2. 接入 `/sources`、`/publish`、`/publication/state`、`/republish` 管理面和 source-managed 定义规则；
3. 按产品要求评估 Standalone 双进程监督方案。

---

## 12. 风险与待确认事项

| 风险/待确认 | 影响 | 建议/默认处理 |
| --- | --- | --- |
| 当前分支无 Data Development Data Service Node / Revision | 无法直接复刻上游发布来源；需要调整产品流程 | V1 直接 SQL 编排（默认）；Provider SPI 保留；如必须从数据开发节点发布，需追加 Phase 4 并评估工作量 |
| 公网响应是否必须严格沿用 `{code,msg,data}` envelope | 影响外部调用方契约与 `Result` 复用 | 默认沿用；`DataServiceServer` 作为部署宿主复用 `yak-ops-api` 的 `Result`/`BaseController`，不新建包装类；若评审反对宿主依赖 API，可将 `Result` 等下沉 common 后统一调整 |
| Standalone 单 JVM 与「独立进程」要求 | 本地/测试模式下稳定性隔离不如生产彻底 | 生产发行/Compose 强制独立进程；Standalone 沿用 AlertServer 既有单 JVM 模式；如严格要求，追加双进程 entrypoint/supervisor 任务 |
| 多实例维护任务并发 rollup | 可能双算或漏删日志 | 使用 Registry 分布式锁或 DB 行锁保证同一小时只执行一次；DAO/事务测试覆盖 |
| 共享限流在 PostgreSQL/H2 的 CAS 方言 | 不同 DB upsert/冲突行为不同 | 用 `DatabaseIdProvider` 分方言 Mapper 或可移植 CAS+重试；H2 集成测试 + MySQL/PG SQL 审阅/容器验证 |
| Gateway 转发导致 client IP 变为网关 IP | IP 白名单/黑名单误判 | 默认不信任 XFF；部署必须配置 `YAK_DATA_SERVICE_TRUSTED_PROXIES` 为网关网络 CIDR；文档与 compose 示例明确 |
| Java 8 下缓存/解析库兼容性 | 引入新依赖风险 | 优先复用现有 Guava Cache 与 MyBatis-Plus 传递的 jsqlparser；如需 Caffeine 固定 Java 8 兼容版本（2.9.x），不使用 Java 11+ 版本 |
| 存量数据库升级 | 仅改基线 SQL 不会更新已有库 | 提供三库增量迁移 SQL 文档；是否在 `YakOpsManager` 做启动强校验需评审确认（避免未迁移环境启动阻断） |
| Public HTTP 路径 `/**` 与 context path | Spring Boot 2.7 AntPathMatcher 解析多级 path 需正确处理 | 单独封装 path 提取并做规范化；单测覆盖嵌套路径、尾部斜杠、编码 |
| 前端公网调用 vs 管理测试 | 调试页面不应绕过审计/权限 | 调试统一走管理面 `/test` -> RPC -> DataServiceServer；公网 URL 只读展示与复制 |

---

## 13. 附录：上游关键文件 → 当前分支落点

| 上游路径（v0.1.0） | 当前分支目标 |
| --- | --- |
| `.../dataservice/domain/*` | `yak-ops-data-service-core/.../dataservice/domain/*`（Java 8 POJO） |
| `.../dataservice/access/*` | `yak-ops-data-service-core/.../dataservice/access/*` |
| `.../dataservice/execution/*` | `yak-ops-data-service-core/.../dataservice/execution/*`（executor 适配现有 datasource plugin） |
| `.../dataservice/runtime/*` | `yak-ops-data-service-core/.../dataservice/runtime/*`（Guava Cache 或 Java 8 兼容缓存） |
| `.../dataservice/documentation/*` | `yak-ops-data-service-core/.../dataservice/documentation/*` |
| `.../dataservice/observability/*` | `yak-ops-data-service-core/.../dataservice/observability/*` |
| `.../dataservice/publication/*` | `yak-ops-data-service-core/.../dataservice/publication/*`（V1 保留 SPI，不接 Provider） |
| `.../dataservice/dao/*` | `yak-ops-dao/entity`、`mapper`、`repository/dataservice`（按当前 DAO 规范） |
| `.../dataservice/config/*` | `yak-ops-data-service-core/.../config/DataServiceCoreConfiguration`；Server 配置放 server 模块 |
| `.../controller/v1/DataService*Controller`（管理面） | `yak-ops-api/controller/dataservice/DataService*Controller`（`projects/{projectCode}/data-service`，继承 `BaseController`） |
| `.../controller/v1/DataServiceInvocationController` | `yak-ops-data-service-server/.../controller/v1/DataServiceInvocationController` |
| `.../dataservice/repository/*`（限流/统计事务） | `yak-ops-dao/repository/dataservice/*` + Mapper XML（按 DAO 规范） |
| `yak-ops-business-data-development/.../DevelopmentDataServiceNodeSourceProvider.java` | Phase 4 可选；V1 不迁移 |
| `yak-ops-ui/src/pages/data-service/**`、`services/data-service/**` | `yak-ops-ui/apps/web/app/data-service/**`、`yak-ops-ui/apps/web/service/data-service/**` |
---

## 14. 后续迭代实现记录（2026-12-25）

- **参数契约**：`ParameterDoc` 增加 `defaultValue`、`operator`、`location`；文档保存校验默认值/操作符/位置，
  OpenAPI 输出 `default`、`x-yak-operator` 与 `requestBody`（BODY 参数）；运行时通过
  `DataServiceParameterBinder` 做必填校验、默认值填充、类型转换、`LIKE`/`IN` 值转换，并支持 POST JSON Body。
- **响应字段自动解析**：`DataServiceQueryResponse` 携带 `columnTypes`；测试调用成功后由
  `DataServiceDocumentationService.syncResponseFields` 按 JDBC 元数据同步响应字段并保留同名字段文档。
- **基础告警**：新增告警规则/事件表与 `DataServiceAlertService`；调用审计后按失败率/平均耗时评估阈值，
  使用数据库 CAS 冷却控制，支持站内告警事件与异步 Webhook；API 详情提供规则/事件面板，新增项目级「告警事件」页面。

## 15. 后续迭代实现记录（消费方详情与用量）

- **调用归属**：`t_yak_ops_data_service_call_log` 新增 `consumer_id`，运行时授权上下文携带消费方 ID，
  调用审计落库时记录；日志查询支持按 `consumerId` 过滤。
- **消费方用量聚合**：新增 `DataServiceConsumerUsageVO` 与 `DataServiceConsumerService.getUsage`，
  按 24h/7d/30d 返回总调用、成功率、失败数、平均耗时、总行数、趋势桶、Top API 用量与各 Key 区间调用量。
- **管理接口**：新增 `GET /projects/{projectCode}/data-service/consumers/{consumerId}/usage`。
- **前端**：新增消费方独立详情/用量页面 `/data-service/access/:consumerId`（信息概览、用量指标卡、
  调用趋势图、API 用量、Key 用量、最近调用与日志跳转），API 调用列表增加「详情与用量」入口，
  调用记录页支持 `consumerId` URL 筛选。

## 16. 后续迭代实现记录（向导模式 / 高级 SQL / 保存前预检）

### 向导模式
- 编辑器新增「脚本模式 / 向导模式」切换；向导复用现有数据源元数据能力（数据库、Schema、表、字段）：
  - 选择数据库 / Schema / 表，支持表名搜索与字段类型、主键、注释展示；
  - 勾选返回字段（未勾选时生成 `SELECT *`）；
  - 过滤条件构建：`=`、`<>`、`>`、`>=`、`<`、`<=`、`LIKE`（自动生成 `CONCAT('%', :param, '%')`）；
  - 排序字段与升降序；
  - 实时预览生成的 SELECT，应用到脚本编辑器后可继续手动编辑和配置参数契约。
- 表引用规则：存在 Schema 时使用 `schema.table`；MySQL / Doris / StarRocks / ClickHouse / OceanBase 无 Schema 时使用 `database.table`；其余使用 `table`。

### 高级 SQL（动态标签）
- 新增 `DataServiceDynamicSqlRenderer`，支持 MyBatis 风格标签：
  - `<where>`：自动去除首个 `AND/OR` 并在非空时添加 `WHERE`；
  - `<if test="...">`：支持 `null`、布尔、数字、字符串、`!=`/`==`/`>`/`>=`/`<`/`<=`、`and`/`or`/`not`、括号以及 `.length` / `.size()`；
  - `<choose>/<when>/<otherwise>`；
  - `<trim prefix suffix prefixOverrides suffixOverrides>`；
  - `<foreach collection item index open separator close>`，内部使用 `#{item}` / `#{item.field}` 绑定占位符；
  - `foreach` 的 `collection` 名称自动纳入请求参数契约与文档参数列表。
- 动态参数未在契约中标记必填时默认非必填；显式契约 `required=true` 时仍强制校验。
- 每次运行时先渲染模板，再对渲染结果执行单条只读 SELECT 校验，防止动态分支绕过只读限制；渲染后的 SQL 与绑定值进入原有缓存 Key。

### 保存前预检
- 新增接口 `POST /projects/{projectCode}/data-service/precheck`：
  - 校验数据源归属当前 Project；
  - 校验单条 SELECT / 动态标签结构，并返回 `dynamic`、`parameterNames` 与无参数渲染的 `previewSql`。
- 编辑器新增「校验 SQL 与数据源」按钮，同时调用现有数据源连接测试并展示预检结果。

## 17. 后续迭代实现记录（目录 / 标签 / 负责人 / 可见范围）

- **元数据字段**：`t_yak_ops_data_service_api` 新增 `directory`、`tags`、`owner`、`visibility`；
  创建/更新接口支持校验：目录自动规范为 `/a/b` 形式且 ≤128 字符；标签去重、最多 5 个、每个 ≤20 字符；
  负责人 ≤64 字符；可见范围仅允许 `PROJECT` / `PRIVATE`，默认 `PROJECT`。
- **目录接口**：新增 `GET /projects/{projectCode}/data-service/directories`，按当前用户可见范围返回去重目录列表；
  列表接口支持 `directory` 精确筛选，关键词搜索同时匹配名称、路径、目录、标签与负责人。
- **可见范围控制**：
  - `PROJECT`：项目成员均可查看；
  - `PRIVATE`：仅负责人与项目管理员（项目 owner / 项目管理员 / 系统管理员）可见；
  - 列表按可见范围过滤（分页查询在 DAO 层过滤）；新增 `DataServiceVisibilityInterceptor` 对
    `/projects/*/data-service/**` 中带 `{id}` 或 `apiId` 参数的请求统一拦截，不可见时返回数据服务不存在；
  - `ProjectService` 增加非抛异常的项目写权限判断方法用于可见性计算。
- **前端**：
  - 编辑页新增目录、负责人、可见范围、标签字段及校验；
  - API 集市新增目录筛选、目录/标签展示、负责人与可见范围列；
  - API 详情页展示目录、标签、负责人、可见范围。

## 18. 后续迭代实现记录（请求/响应过滤器）

- **配置模型**：`DataServiceApiRequest` / `DataServiceApiVO` / `DataServiceVersionVO` 增加
  `filterConfig`，数据结构为：
  - `request`：有序请求转换规则列表，每条包含目标参数 `target`、引擎 `engine`（`FUNCTION` / `SPEL`）、
    表达式 `expression`；目标参数必须存在于当前 SQL 命名参数中，最多 20 条；
  - `response`：响应字段裁剪（`includeFields` 保留、`excludeFields` 排除，最多各 100 个）与脱敏规则
    `masks`（字段名、类型、自定义正则与替换内容），脱敏字段最多 100 个且不能重复；
  - 过滤配置持久化到 `t_yak_ops_data_service_api.filter_config_json`，发布时复制到
    `t_yak_ops_data_service_api_version.filter_config_json`，线上调用读取版本快照，版本对比新增「过滤器」
    差异项，回滚版本时同步恢复过滤器配置。
- **请求参数转换**：
  - 新增 `DataServiceFilterExpressions` 与 `DataServiceFilterProcessor`，在执行参数契约校验与 SQL
    绑定前按顺序执行转换；转换后的值参与必填/默认值/类型/操作符处理，并进入 SQL 绑定与缓存 Key；
  - 内置函数 `FUNCTION` 支持嵌套组合：`trim`、`upper`、`lower`、`default`、`coalesce`、`prefix`、
    `suffix`、`concat`、`replace`、`regexReplace`、`substring`、`today`、`now`、`formatDate`、`addDays`；
  - `SPEL` 使用 `SimpleEvaluationContext` + 只读 Map 属性访问器执行，仅支持参数变量、比较、逻辑与三元
    表达式，禁用方法调用、构造器、类型引用与 Bean 引用；缺失参数解析为 `null`；
  - 保存/发布时校验表达式语法、函数名与参数个数、字面量正则与日期格式。
- **响应字段处理**：
  - `DataServiceInvoker` 在查询返回后执行字段裁剪与脱敏（脱敏在字段裁剪之后），不影响 Runtime 缓存中的
    原始结果，缓存命中时同样按当前版本配置处理；
  - 内置脱敏类型：`PHONE`（保留前 3 后 4）、`EMAIL`（保留首字符与域名）、`ID_CARD`（保留前 6 后 4）、
    `NAME`（保留首字符）、`BANK_CARD`（保留后 4）、`CUSTOM`（可选正则替换，缺省替换为 `****`）；
  - 响应 `columns`、`columnTypes` 与 `rowCount` 同步裁剪结果，空值保持为空；测试调用后的响应文档同步
    按裁剪后的列生成。
- **前端**：
  - 编辑页新增「过滤器」区块：请求转换规则列表（目标参数、引擎、表达式，支持增删）、响应保留/排除字段、
    响应脱敏规则列表（字段、类型、自定义正则/替换，支持增删），并做前后端一致的字段与数量校验；
  - API 详情页「服务配置」与版本快照弹窗展示过滤器摘要；新增共享标签与字段列表解析工具及前端单测。

## 19. 后续迭代实现记录（操作栏优化与下线编辑约束）

- **API 集市操作栏**：操作列改为紧凑的行内操作「详情 / 编辑 / 下线（或重新上线、发布草稿）」，
  调试、复制调用地址、复制 cURL 与删除收拢到图标「更多」菜单，避免长下拉菜单与操作列错位。
- **下线后才允许编辑**：
  - 后端 `DataServiceApiService.updateApi` 在 API 处于运行中（`enabled=true`）时拒绝保存，
    返回「请先下线数据服务后再编辑」；
  - 集市列表与详情页的编辑入口在运行中禁用并提示，详情页按钮显示「下线后编辑」；
  - 直接访问编辑页且 API 运行中时展示锁定提示，支持「下线并编辑」一步完成下线后进入编辑。
- 测试同步调整：核心集成测试覆盖在线编辑被拒绝，E2E 测试覆盖下线编辑并重新上线后旧版本仍提供服务。

## 20. 后续迭代实现记录（可复用脱敏策略）

- **策略模型**：新增 `t_yak_ops_data_service_mask_policy`，项目级维护 `name`、`mask_type`、
  `pattern`、`replacement`、`description`、`builtin`、`enabled`；`UNIQUE(project_code, name)`。
  项目首次查询策略时自动初始化 5 个内置策略（手机号 / 邮箱 / 身份证号 / 姓名 / 银行卡号），
  内置策略只读；自定义策略支持增改删。
- **管理接口与页面**：
  - 新增 `GET/POST/PUT/DELETE /projects/{projectCode}/data-service/mask-policies`；
  - 新增数据服务导航「脱敏策略」页面 `/data-service/mask-policies`，支持列表、新建、编辑、删除，
    CUSTOM 策略支持正则与替换内容配置；
  - 自定义策略被 API 草稿或任意版本快照引用时禁止禁用与删除；策略变更会实时作用于引用它的 API。
- **过滤器集成**：
  - `DataServiceFilterConfig.MaskRule` 新增 `policyId`，保存/发布时校验策略归属当前项目且已启用；
    旧的内联 `type/pattern/replacement` 配置继续兼容；
  - 运行时由 `DataServiceInvoker` 解析项目策略，`DataServiceFilterProcessor` 按策略执行脱敏；
    策略缺失或禁用时失败关闭，不返回明文；
  - 编辑器脱敏规则改为「响应字段 + 脱敏策略」选择，旧配置自动匹配内置策略；详情页与版本快照按策略
    名称展示摘要。
- **测试**：新增策略单元测试、核心集成测试（默认策略初始化、引用保护、非法策略校验）及 HTTP E2E
  （策略引用与策略更新实时生效）。

## 21. 后续迭代实现记录（体验走查优化）

针对 `docs/data-service/data-service-ux-review-2026-12-25.md` 的 P1 与高价值 P2 项完成以下优化：

- **错误提示体系**：
  - `ApiExceptionHandler` 对 `IllegalArgumentException` 直接返回原始业务消息，不再包装
    `request parameter … is not valid`；`DataServiceNotFoundException` 保持业务消息；
  - 管理面测试调用失败不再附加 `data service runtime error:` 前缀；
  - 前端业务错误不再统一追加「请稍后重试」，仅服务端内部错误保留该提示；
  - 前端前置校验自定义脱敏正则、IP/CIDR、Key 限流与过滤器表达式，减少无效请求。
- **高危操作与状态约束**：
  - 下线 API、停用/轮换/删除 API Key、删除 IP 规则统一增加二次确认，明确「旧 Secret 立即失效」等后果；
  - 运行中 API 禁止删除，需先下线，与编辑门禁保持一致；
  - 脱敏策略删除保留确认。
- **数据契约准确性**：
  - 分页响应新增 `totalNumCapped`，当 `totalNum` 受 `maxRows` 截断时为 `true`，调试页展示「上限内共 N 行」；
  - 文档与 OpenAPI 增加过滤器摘要、`x-yak-request-transforms`、`x-yak-response-exclude-fields`、
    `x-yak-response-masks` 以及响应字段 `x-yak-masked` / `x-yak-mask-policy` 标注；
  - 调用方 Key 创建默认继承调用方默认限流（留空传 `null` 由后端回退）；
  - 调用日志新增来源 IP（`client_ip`）；
  - 运行概览拆分调用方错误（4xx）与服务端失败（5xx），告警新增 `SERVER_ERROR_RATE` 指标，
    触发文案改为「达到阈值」；
  - 查询结果统一将日期/时间类型转换为 `java.util.Date`，避免 DATE 与 DATETIME 序列化格式不一致。
- **工作流与可达性**：
  - API 详情页新增吸顶锚点导航，可快速跳转服务配置、版本发布、接口文档、访问控制、运行监控、告警与
    调用记录；
  - 编辑器与接口文档增加 dirty 标记、离开确认与刷新拦截；文档保存按钮仅在存在修改时可点；
  - 文档参数编辑改为带列头的紧凑布局，分页参数单独展示；OpenAPI 增加复制按钮；
  - 调试页预填合同默认值与分页默认值、布尔参数使用下拉、错误参数高亮、响应支持复制/下载 JSON、
    展示管理员调试跳过鉴权提示与空态新建 CTA；
  - 调用记录筛选同步到 URL，详情页跳转携带 `apiId`，支持近 7 天/30 天快捷日期、详情展示来源 IP、
    Request ID 快捷复制；概览热点 API 与近期失败增加日志下钻链接；
  - 向导数据库改为可搜索下拉并隐藏系统库；过滤器表达式校验与内置函数提示、动态 SQL 标签报错补充
    未闭合标签与行号；
  - 运行时缓存/熔断关闭时置灰对应参数；无调用数据时成功率展示「—」；
  - 告警事件支持「全部标记已读」；
  - 数据服务导航分组为「服务开发 / 消费与授权 / 服务运维」，并将「API 集市」更名为「API 管理」、
    「API 调用」更名为「调用方管理」。

## 22. 后续迭代实现记录（第二轮体验走查优化）

针对 `docs/data-service/data-service-ux-review-2026-12-26.md` 的 P1 与 P2 项完成以下优化：

- **升级兼容（N1）**：
  - 新增 `DataServiceSchemaGuard`，数据服务启动时检查必需表与增量列；缺失列自动执行
    `ALTER TABLE ... ADD COLUMN` 并打印 `[Data Service]` 警告，缺失表打印醒目 ERROR 并提示按
    `migration.md` / 基线 SQL 补齐；支持 `data-service.schema.auto-migrate=false` 关闭自动补列；
  - 同步补充 `migration.md`、生产与 standalone 部署说明。
- **路由级未保存保护（N2）**：
  - 编辑器与接口文档接入 `LeaveGuardProvider` / `useUnsavedChanges`（`useBlocker` + `beforeunload`），
    覆盖侧栏、顶部返回/链接、浏览器前进后退等应用内导航；编辑器保存/放弃后跳过确认弹窗。
- **SQL 预检增强（N3 / N4）**：
  - 预检在表结构解析通过后，使用 `SELECT * FROM (<预览 SQL>) __yak_ds_precheck WHERE 1 = 0`
    在目标数据源轻量验证表/列存在性，失败转换为「表不存在 / 列不存在 / 列名存在歧义」等中文提示；
    无法执行校验时在结果中明确标记「未执行表/列存在性校验」；
  - JSqlParser 语法错误转换为中文提示（行列号、无法识别标记、常见关键字拼写建议），原始异常信息通过
    `technicalDetail` 返回并在预检结果「技术详情」中折叠展示。
- **监控口径与交互（N5 / N6 / N7 / N8）**：
  - 单 API Runtime 状态新增 `clientErrorCalls` / `serverFailureCalls`，接口、RPC 与详情卡片同步拆分
    4xx/5xx，成功率补充口径说明；告警说明文案补齐「服务端错误率（5xx）」；
  - 调试页按错误参数为对应输入添加 `aria-invalid`、`aria-describedby` 与红色边框，Request ID 复制按钮
    改为显式文本；
  - 数据服务侧栏「告警事件」接入未读数角标，30 秒轮询并在标记已读后随查询失效刷新；
  - 概览失败调用/4xx/5xx 指标增加口径提示，错误码分布按 4xx 橙色/5xx 红色区分；概览与调用记录补充
    「调用日志异步落库，约 1 秒延迟」说明；过滤器增加可展开的内置函数说明面板。
- **测试**：新增 SQL 语法错误中文化/表列预检/启动补列单测，E2E 覆盖单 API Runtime 4xx/5xx 拆分及
  缺失表、缺失列、语法错误预检场景。
