# yak-ops-agent（AgentScope Python harness）

Data Ops 平台级智能助手（当前已接入数据同步任务/实例/日志与数据源目录；能力随工具领域扩展），基于 AgentScope 构建。
平台侧契约与安全边界见 `yak-ops-openapi/`（契约基线与 agent 白名单）。

## 定位

- 身份：`yak_agent/prompts/AGENT.md` 定义平台级助手身份与全局规则；具体能力由本次会话已接入的工具领域决定，未接入的模块不承诺操作；
- 消费方形态：外部 agent 进程（Python），通过 yak-ops REST API 接入；
- 编排：AgentScope `Agent`（ReAct 循环）开箱即用；本仓库零自定义框架代码；
- 安全模型：读工具自动执行（只读快路径）；写工具一律走 **HITL 人工确认**（`RequireUserConfirmEvent`），非交互模式默认拒绝写操作；
- PTC 对齐：`ContextConfig.tool_result_limit` 与客户端 16KB 截断保证中间结果不撑爆上下文。

## 系统提示词（文件化，不写死在代码里）

`yak_agent/prompts/` 按角色拆分，`build_agent` 按当前注册的工具领域自动组合：

```
prompts/
├── AGENT.md               # 平台身份 + 全局工作规范 + 能力边界
├── domains/
│   ├── data-sync.md       # 数据同步领域规则（创建/发布/实例/日志）
│   └── datasource.md      # 数据源目录规则
└── sections/
    ├── ptc.md             # 分析脚本（启用 PTC 时注入）
    └── workspace.md       # 工作区回读（有会话工作区时注入）
```

- 新增工具领域 = 在 `operations.yaml` 加 `domain` + 新增 `prompts/domains/<domain>.md`，无需改 Python 代码；
- 缺文件启动即失败（`main()` 会校验），部署可用 `YAK_AGENT_PROMPT_DIR` 指向自定义身份/规则目录；
- AgentScope 2.0 本身只接收 `system_prompt` 字符串（另有 `on_system_prompt` middleware），没有内置 agent.md 约定，因此这里用「文件 + 组合」的方式实现。

## 内置能力

| 能力 | 说明 |
| --- | --- |
| **Skill（技能）** | `yak_agent/skills/` 按领域分层：`data-sync/create` 创建/修改任务的参数骨架与校验规则（`data-sync-create`）；`data-sync/troubleshooting` 数据同步排障知识（`data-sync-troubleshooting`）；`platform/current-time` 服务器时间口径（`current-time`，配合 `get_current_time` 工具）。模型按需加载 |
| **审计留痕** | 每次工具调用落 JSONL（`logs/audit/YYYY-MM-DD.jsonl`，`YAK_AGENT_AUDIT_DIR` 可改）：时间、工具、脱敏参数、成功与否、耗时——`parameters_json` 类参数只记占位符，不落盘数据源凭据 |
| **短期记忆** | Agent 内部 context：同一会话内后续问题复用已取数据（省 token） |
| **长期记忆** | ReMe 跨会话记忆（`daily/` + `digest/`）加一条常驻 profile：用户显式设定的称呼/偏好随 system prompt 注入，默认 300 token，「你是谁」类问题首轮即可用，无需先检索。详见下节 |
| **Middleware** | `CacheAwareReplyBudgetControlMiddleware`：单回复加权 token 预算（只计非缓存输入 + 输出 ×2，`YAK_AGENT_REPLY_TOKEN_BUDGET` 默认 25000），避免长会话把缓存命中的上下文重复计费；超限后收敛不再调工具——长回合的成本/时延护栏；`TracingMiddleware`：OpenTelemetry 全链路追踪，未配置 TracerProvider 时零开销，配置 collector（OTLP）后输出完整 span 树（reply/model_call/tool 层级含 token 计数与 HITL 状态） |
| **PTC（程序化工具调用）** | `run_analysis_script`：**默认关闭**（`YAK_AGENT_PTC_ENABLED=true` 才注册），开启后每次运行仍需人工确认。模型写 Python 脚本在受限执行器里跑，脚本经生成的只读 `yak_agent_sdk` 调 yak-ops API（含 `download_task_log` 全量日志），**只有结论进上下文**；SDK 不含任何凭据（宿主代理按每次运行的临时 token 注入身份），写操作在 SDK import 时硬禁，静态预检拒绝写符号，超时/输出截断/全量审计 |
| **会话工作区** | 每会话持久目录（`sessions/{sid}/workspace/`）：脚本产物跨轮存活；stdout 超长时自动 offload 落盘；`read_workspace_file` / `list_workspace_files` 只读工具回读（路径逃逸防护）。执行后端可插拔：本地=cocoon 沙箱（默认）或受限子进程，生产=DockerWorkspace |

### 长期记忆

- **常驻 profile**：`memory/<owner>/profile.json`（用户级，跨工作区生效）与 `memory/<owner>/w-<workspace>/profile.json`（工作区级，覆盖同名字段）。用户说「记住 / 你叫 X / 以后都…」时立即写入用户级，并随 system prompt 注入；预算 `YAK_AGENT_PROFILE_BUDGET_TOKENS`（默认 300，`0` 关闭读写）。
- **检索记忆**：ReMe 的 `daily/` 与 `digest/`（dream 每天 23:00 合并）；每轮按用户消息注入 hint（`YAK_AGENT_MEMORY_BUDGET_TOKENS`，默认 1500），`memory_search` 负责长尾检索。
- **存量兼容**：结构化 profile 为空时，用 `digest/personal/*.md` 的 `description` 作为初始化摘要。
- **删除语义**：`DELETE /agent/memory` 只清当前工作区；`?all=true` 才删除用户级 profile。

## 工具（数据同步 8 读 + 8 写，数据源目录 4 读）

| 数据源目录工具（只读，自动执行） | REST 端点 |
| --- | --- |
| `list_data_sources` | `GET /projects/{code}/datasources`（keyword/type 过滤，密码脱敏） |
| `get_data_source` | `GET .../datasources/{id}`（默认 database、连接配置，密码脱敏） |
| `list_data_source_tables` | `GET .../datasources/tables`（库下表 + primaryKeys） |
| `list_data_source_columns` | `GET .../datasources/tableColumns`（字段、类型、主键） |

新建/修改同步任务时，先用以上工具取得真实的 datasourceId、库、表和字段，再构造
`parameters`；不允许编造数据源 ID 或表名。

| 读工具（自动执行） | REST 端点 |
| --- | --- |
| `list_sync_tasks` | `GET /projects/{code}/data-sync/tasks`（keyword/status 过滤） |
| `get_sync_task` | `GET .../tasks/{taskCode}`（含 parameters 模板、revision、definitionVersion） |
| `preview_sync_task` | `POST .../tasks/preview`（校验参数并渲染 YAML，无副作用） |
| `get_sync_overview` | `GET .../overview` |
| `list_sync_instances` | `GET .../instances`（status/taskCode 过滤） |
| `get_sync_instance_detail` | `GET .../instances/{id}` |
| `query_task_log` | `GET /log/detail`（日志分页，limit≤1000） |
| `download_task_log` | `GET /log/download-log`（完整日志文件一次下载，PTC 分析用） |

| 写工具（需人工确认） | REST 端点 |
| --- | --- |
| `create_sync_task` | `POST .../tasks` |
| `update_sync_task` | `PUT .../tasks/{taskCode}`（带 expectedRevision 乐观锁） |
| `publish_sync_task` | `POST .../tasks/{taskCode}/publish` |
| `unpublish_sync_task` | `POST .../tasks/{taskCode}/unpublish` |
| `run_sync_task` | `POST /executors/start-workflow-instance`（workflowCode，需确认） |
| `delete_sync_task` | `DELETE .../tasks/{taskCode}`（不可恢复） |
| `stop_task_instance` | `POST .../task-instances/{id}/stop` |
| `force_success_task_instance` | `POST .../task-instances/{id}/force-success` |

宿主侧只读工具：`get_current_time`（agent 服务器当前时间：平台时区 Asia/Shanghai、UTC、接口用的 UTC `yyyy-MM-dd HH:mm:ss`、epoch 毫秒），用于时间问答与相对时间窗口计算，无需确认。

安全边界（宿主侧固化，模型不可见/不可传）：凭证注入（每请求的 session cookie 或 token）、projectCode 来自会话绑定的工作空间、`Result<T>` 业务码校验、16KB 截断、写操作 HITL 确认。

## 使用体验（完整 agent 流程示例）

```
你> 照着 orders_daily 建一个 orders_daily_v2，目标表改成 orders_v2
    → list_sync_tasks（找 orders_daily）→ get_sync_task（取参数模板）
    → preview_sync_task（校验 YAML）
    → —— 需要确认的操作 ——  create_sync_task({...})  确认执行? [y/N] y
    → 创建成功（OFFLINE）→ publish_sync_task（再次确认）→ 已上线
你> 最近一次失败是什么原因
    → list_sync_instances(status=FAILURE) → query_task_log → 结论 + 实例 ID/日志行
你> 把任务 42 删了
    → 模型先说明影响并建议以下线替代 → delete_sync_task（确认框）→ 用户拒绝则停止
```

## 安装

```bash
cd yak-ops-agent
python -m venv .venv
.venv/Scripts/python -m pip install -e . -i https://pypi.tuna.tsinghua.edu.cn/simple
```

依赖清单见 `pyproject.toml`（含 AgentScope、FastAPI/uvicorn、httpx、Pydantic、cocoon 沙箱等）；开发环境用 `pip install -e ".[dev]"` 一并安装 ruff 与 pre-commit。

CI 使用 uv 和已提交的 `uv.lock` 保证依赖可复现；本地推荐用同一套命令：

```bash
python -m pip install 'uv==0.13.6'
cd yak-ops-agent
uv sync --locked --extra dev
uv run python -m unittest discover -s tests -q
uv run ruff check yak_agent tests smoke
uv run ruff format --check yak_agent tests smoke
```

要求 Python 3.11+（AgentScope 2.0 硬要求）。

## CI

`.github/workflows/agent-ci.yml` 在 `yak-ops-agent/**` 或 `yak-ops-openapi/**`
变更时运行三个独立 job：`Lint`（ruff）、`Test (3.11/3.12)`（unittest +
coverage artifact）、`Agent Contract`（allowlist/registry/OpenAPI 一致性）。
本地等价命令见上方 uv 段落；不依赖真实模型、Java 后端或外部服务。

## 配置

复制 `.env.example` 为 `.env`，只需填写模型接入：`LLM_BASE_URL`（openai-compatible 端点）、`LLM_API_KEY`、`LLM_MODEL`。

平台账号与项目不再写入配置：用户身份与工作空间由前端逐请求传入（见下方"鉴权两层"）。CLI 用 `--project-code` 指定工作空间，用 `--session-id` 或 `YAK_OPS_TOKEN` 认证。

## 运行

```bash
# 交互 CLI（写操作逐条确认）
.venv/Scripts/python -m yak_agent.cli --project-code <workspaceId>
# 单问（非交互，写操作自动拒绝）
.venv/Scripts/python -m yak_agent.cli --project-code <workspaceId> "现在有哪些同步实例在运行？"
# HTTP 服务（给前端消费；默认 127.0.0.1:8090）
.venv/Scripts/python -m yak_agent.server
```

## HTTP 接口（前端对接）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/agent/sessions` | 创建会话 → `{sessionId}` |
| POST | `/agent/sessions/{sid}/messages` | 发消息（body `{message}`）→ **SSE 事件流**；忙时可加 `?queue=true` 排队 |
| POST | `/agent/sessions/{sid}/confirm` | 确认/拒绝挂起的写操作（body `{approved: bool 或 [bool...]}`） |
| GET | `/agent/sessions` | 列出**当前用户在当前工作空间**的已持久化会话（含 `usage`、`contextTokens`） |
| GET | `/agent/sessions/{sid}` | 会话状态、`usage` 与 `context` 上下文容量（见下） |
| GET | `/agent/sessions/{sid}/queue` | 当前排队消息 `items[]`（`queueId`/`position`/`createdAt`/`messagePreview`）与 `max` |
| DELETE | `/agent/sessions/{sid}/queue/{queueId}` | 取消一条未开始的排队消息（已开始 409，不存在 404） |
| DELETE | `/agent/sessions/{sid}` | 删除会话（进行中的会话返回 409，需先结束本轮） |
| GET | `/health` | 存活检查 |

**忙时排队（可选，前端按需接入）**：不带 `?queue=true` 的调用行为完全不变（忙时 409）。
带 `?queue=true` 且会话忙时，消息进入 FIFO 队列（默认上限 5，满则 429；
`YAK_AGENT_SESSION_QUEUE_MAX=0` 关闭排队），SSE 先收到 `queue_waiting`
（每 15s 心跳一次，按 `queueId` 幂等更新位置），当前回合结束后自动开始并
收到 `queue_started` 与后续正常事件；取消则收到 `queue_cancelled`
（`reason`：`cancelled` / `session_deleted` / `start_failed`）。队列只在
进程内存中：重启后未开始的消息丢失，前端应提示用户重发。

**上下文容量（`context`）**：`GET /agent/sessions/{sid}` 返回最近一次模型调用的真实上下文占用，
历史会话返回最后一次落盘的快照：

```json
{
  "usedTokens": 356000,
  "limitTokens": 1000000,
  "triggerTokens": 700000,
  "ratio": 0.356,
  "averageCacheHitRate": 0.985,
  "compressed": false,
  "breakdown": [
    {"key": "messages", "label": "消息", "tokens": 298000, "ratio": 0.837},
    {"key": "tools", "label": "系统工具", "tokens": 35000, "ratio": 0.099},
    {"key": "skills", "label": "技能", "tokens": 4300, "ratio": 0.012},
    {"key": "systemPrompt", "label": "系统提示词", "tokens": 1400, "ratio": 0.004},
    {"key": "other", "label": "其他", "tokens": 17300, "ratio": 0.048}
  ]
}
```

- `usedTokens` 是**原始**输入 token（含缓存读取），不是计费口径；`usage` 仍是计费口径（缓存读取不计费），两者不要相加。
- `breakdown` 按组件估算后归一化到 `usedTokens`，合计恒等于 `usedTokens`；`other` 含压缩摘要与格式开销。
- `averageCacheHitRate` = 累计 `cacheInputTokens / inputTokens`；`limitTokens` 取 `LLM_CONTEXT_SIZE`，`triggerTokens` 为 70% 压缩阈值。
- `GET /agent/sessions` 列表额外返回 `contextTokens`，便于会话列表展示。

**鉴权两层**：

1. **服务层**（保护 agent 服务本身）：配置 `YAK_AGENT_SERVICE_TOKEN` 后所有端点要求 `Authorization: Bearer <token>`；未配置时仅接受 loopback 调用，非本机来源 401。
2. **用户层**（数据权限边界，与原后端同一套登录认证）：前端每次请求携带三个头——`X-Yak-Session-Id`（登录换得的 sessionId）、`X-Yak-User-Id`（平台用户 id）、`X-Yak-Workspace-Id`（当前工作空间，即 projectCode）。服务端用 sessionId 调 `GET /users/get-user-info` 反查用户并校验前端传入的 user id 一致，再调 `GET /projects` 校验该工作空间已授予该用户（401/403 透传）。会话与工作空间强绑定，之后**所有工具调用与 PTC 脚本都以该用户身份、该工作空间为 projectCode 执行**。归属键优先用「用户 id + createTime」派生；`createTime` 缺失的历史用户退化为登录 session 绑定的进程内非持久身份，会话只在当前进程内可用、不落盘，避免自增 id 复用继承旧会话。确认动作的调用方写入审计。

SSE 事件类型：

| 事件 | 说明 |
| --- | --- |
| `progress` | 安全的用户可见阶段提示（`phase` / `title` / `status`），不包含模型内部推理文本 |
| `text_delta` | 回复文本增量（`delta`，带 `replyId` / `blockId`） |
| `thinking_start` / `thinking_end` | 思考阶段边界（同一 `blockId` 分组）；前端只展示阶段状态与耗时 |
| `thinking_delta` | 原始内部推理增量；服务端不向浏览器转发 |
| `tool_start` | 工具调用开始（`tool`、`toolCallId`） |
| `tool_call_delta` | 工具入参 JSON 片段（`delta`） |
| `tool_result_delta` | 工具结果文本片段（`delta`） |
| `tool_result` | 工具调用结束（`state`：success/error/denied/interrupted） |
| `usage` | 单次模型调用 token 用量（含 cache 计数；`contextTokens` 为本次调用的真实上下文大小） |
| `reply_end` | 一轮回复结束（`finishedReason`：completed/interrupted/exceed_max_iters/error，含 `error`） |
| `confirm_required` | 写操作待确认，含 `toolCalls[]` |
| `queue_waiting` | 消息已排队（`queueId`/`position`/`messagePreview`，每 15s 心跳；仅 `?queue=true` 请求，不参与断线重放） |
| `queue_started` | 排队消息开始执行（`queueId`/`turnId`；写入 EventLog，可重放） |
| `queue_cancelled` | 排队消息被取消（`queueId`/`reason`），发后关闭流 |
| `done` / `error` | 本次消息流结束 / 异常 |

**确认期间连接保持打开**——前端收到 `confirm_required` 后调用 `/confirm` 并在同一连接继续接收后续事件。`reply_end` 表示一次模型回复结束，`done` 才表示整轮 Agent 执行结束。

会话按轮持久化（`AgentState` 序列化，`YAK_AGENT_SESSION_DIR` 可配），服务重启后按会话 ID 懒加载恢复；`createTime` 缺失的历史用户不写盘，仅当前进程内可用。服务端口与绑定地址：`YAK_AGENT_PORT` / `YAK_AGENT_HOST`。

## 部署与存储边界

- **单 worker + sticky session**：`SESSIONS`、`EventLog`、确认 future、ReMe
  registry 与消息队列都在进程内，多副本会把同一会话的回合/事件/确认分裂到
  不同进程。要求 uvicorn 单 worker，网关按 `sessionId` sticky；扩容前需先做
  共享事件/会话存储（未实现）。
- **文件存储**：state/meta 原子写（tmp + `os.replace`），崩溃只会留下完整
  旧文件或完整新文件。备份只需 `sessions/`（会话状态与工作区）与 `memory/`
  （用户级长期记忆）两个目录；`logs/audit/` 为审计留痕，可按需归档。
- **保留清理（默认关闭）**：`YAK_AGENT_SESSION_RETENTION_DAYS`（按最后活动
  天数）与 `YAK_AGENT_SESSION_MAX_MB`（按总容量、最旧优先）都为 0 时不启动
  清理任务。启用后只删除**未被当前进程加载**的会话（state/meta/workspace/
  offload 一起删），不删除用户级 `memory/`；首次启用建议
  `YAK_AGENT_SESSION_CLEANUP_DRY_RUN=true` 观察日志。进程重启后，此前被
  访问过而未清理的会话会重新成为清理候选。

## 已知边界

- 前端 assistant drawer 的对接接口由 HTTP 服务（`python -m yak_agent.server`）提供，CLI 为本地运维入口；
- 工具调用审计以 JSONL 形式落盘（`logs/audit/`），可配置重定向；
- 创建/修改任务需要v2 同步需求 `parameters`（scope 和 intent） JSON——system prompt 引导模型从 `get_sync_task` 取模板修改并用 `preview_sync_task` 验证，避免凭空构造；
- 验收（5 个只读 Golden 问题、冷启动稳定性、写操作全生命周期演练）在开发环境以真实模型与真实后端执行；验收脚本强依赖 LLM 与内网后端、运行会产生真实副作用与调用成本，因此**不随仓库分发**。
