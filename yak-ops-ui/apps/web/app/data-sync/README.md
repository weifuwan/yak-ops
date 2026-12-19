# Data Sync 前端维护入口

| 要修改的功能 | 入口 |
| --- | --- |
| 列表、操作权限与按钮 | [列表页](list/page.tsx)、[操作规则](list/task-policy.ts)、[操作按钮](list/task-actions.tsx) |
| 新建任务、路由 | [新建弹窗](create/dialog.tsx)、[路由表](routes.ts) |
| 编辑、草稿恢复、只读回显 | [编辑页](editor/page.tsx) |
| 选择编辑器 | [按范围分发](editor/task-editor.tsx)、[离线与实时模式](editor/modes/index.ts) |
| 单表、多表、整库 | [单表](editor/scopes/single-table/index.tsx)、[多表](editor/scopes/multi-table/index.tsx)、[整库](editor/scopes/database/index.tsx) |
| 表和字段元数据、字段映射 | [Catalog](editor/connectors/catalog/)、[映射](editor/mapping/) |
| 高级配置 | [抽屉](editor/advanced/drawer.tsx)、[通用配置](editor/advanced/)、[实时引擎配置](editor/modes/realtime/) |
| 状态、数据源、预览、保存和发布 | [编辑会话](editor/core/use-editor-session.ts)、[提交](editor/core/use-editor-submit.ts) |
| 表单、旧版回显与提交 | [SyncForm](../../service/data-sync/sync-form.ts)、[请求](../../service/data-sync/native-definition.ts) |
| 列表及实例读取执行快照 | [只读适配器](../../service/data-sync/pipeline/adapter.ts) |

## 任务定义与执行快照

预览和新建提交相同的 parameters，包含 scope 和 intent。intent.version 为 2，与任务发布版本相互独立。表单保留数据源 ID、连接器、同步策略、表选择、字段映射和显式选项。手动表达式按原文保存。服务端 SyncPlanner 按项目解析数据源后生成 definition，忽略客户端同时提交的执行快照。PipelineBuilder 对预览和 Worker 共用组装流程，凭据在组装时注入，预览返回脱敏 YAML。

保存任务时同时存储表单和无凭据的 definition。发布和运行读取已保存的快照，实际连接信息和未显式设置的连接器选项仍由运行环境提供。仅修改名称或备注会复用原快照。旧任务继续使用原执行路径，编辑时读取旧定义，跨 Schema 动态规则或无法保留的自定义转换只读展示。新建草稿使用 sessionStorage 格式 4，旧版未保存草稿需重新填写。

升级请先将 API 与 Worker 更新到相同版本，再上线前端。回退前端时旧编辑器只能读取 definition，重新保存可能丢失新版表单信息。

离线整库在选择来源或手动刷新时获取固定表清单。实时整库保留匹配规则和排除表。修改其中一种行为时，分别进入 [offline-database.tsx](editor/scopes/database/offline-database.tsx) 或 [realtime-database.tsx](editor/scopes/database/realtime-database.tsx)。

## 新增连接器

1. 在后端 yak-ops-task-data-sync 实现 SourceProvider 或 SinkProvider，在 META-INF/services 对应接口文件中注册。声明支持的数据库、执行模式、路径规则、能力和参数。连接凭据只从数据源读取。
2. 检查项目下的 /data-sync/capabilities 和 /data-sync/connectors/options。前端按方向、同步模式和数据库匹配，编辑已有任务时还会匹配持久化的连接器类型。新建时同一组合需要唯一匹配。
3. 对已有数据源类型、路径规则和通用参数控件，前端可以直接使用后端描述。旧版接口只提供数据库列表时，[注册表](../../service/data-sync/connectors/registry.ts) 使用本地能力与服务端列表的交集。若要兼容旧版接口或增加专属展示，在 [source](../../service/data-sync/connectors/source/) 或 [sink](../../service/data-sync/connectors/sink/) 增加定义并注册。
4. 全新数据库还需要平台数据源支持。新的元数据层级在 Catalog 扩展，新的参数控件在 [参数编辑器](editor/advanced/connector/) 扩展。
