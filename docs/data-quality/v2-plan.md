# Data Quality 后续迭代开发方案（V1.1 → V2.2）

Status: Implemented (2026-12-22); V1.1, V1.2, V2.0, V2.1 (batch rule generation, tags, regex/freshness templates) and V2.2 (compare datasets, periodic diff/ratio thresholds) implemented.

关联文档：

- [v1-redesign.md](./v1-redesign.md)：当前已实现的 V1 基础闭环设计与范围。
- [v1.1-migration.md](./v1.1-migration.md)：V1.1 存量环境数据库增量迁移 SQL。
- [v1.2-migration.md](./v1.2-migration.md)：V1.2 存量环境数据库增量迁移 SQL。
- [v2.0-migration.md](./v2.0-migration.md)：V2.0 存量环境数据库增量迁移 SQL。
- [v2.1-migration.md](./v2.1-migration.md)：V2.1 标签表存量环境数据库增量迁移 SQL。
- [v2.2-migration.md](./v2.2-migration.md)：V2.2 对比数据集与周期阈值存量环境数据库增量迁移 SQL。
- [DataWorks 数据质量功能梳理](../research/dataworks-dqc/DataWorks数据质量功能梳理.md)：DataWorks 实测功能清单、字段口径与截图索引。

本文基于当前分支已实现的 V1 能力和 DataWorks 调研，给出后续迭代的优先级、阶段边界和开发方案。原则是**先补齐日常使用闭环，再做运营可见性，再做调度深度联动，最后做规模化配置与高阶校验**；不一次性复刻 DataWorks。

---

## 1. 总体判断与约束

### 1.1 当前 V1 已达到

V1 已经实现一条可运行的基础闭环：

- 目标只来自维度建模已发布模型及其字段元数据，执行时冻结最近一次成功发布的物理表快照。
- 独立规则资产 + 9 个内置模板 + 质量监控（规则集合、WHERE 数据范围、阻塞/告警策略、通知组）。
- 初版支持手动测试运行与生产节点触发绑定；V2.0 起移除节点绑定，调度执行统一由工作流中的 `DATA_QUALITY` 任务节点承载。Worker 执行聚合 SQL；Master 接收 START/FINAL 上报并幂等落库。
- 规则/监控/运行记录/执行详情（本次、历史、原始日志）和基础概览。

### 1.2 后续迭代必须保持的约束

1. 质量目标表、字段和后续可能引入的对比数据集，只能来自项目内已发布的维度建模模型，不允许直接选择任意数据源表。
2. 质量采集 SQL 一律在 Worker 执行，API 进程只负责配置、触发、结果落库与平台数据查询。
3. 所有质量数据按 `project_code` 隔离，配置变更和问题处理记录审计日志；历史执行证据保持快照不可变。
4. 复用现有工作流引擎、隐藏执行工作流、通知组/告警插件、Worker Group 和 Alert 基础设施，不另建调度/告警系统。
5. 不照搬 DataWorks 与阿里云账号体系绑定的概念（工作空间、简单/标准模式、Quota、环境标识、数据地图跳转、Data Agent Token、企业版限制）；yak-ops 中分别用项目、Worker Group、已发布模型和现有通知组表达。
6. 新增/修改表结构同步维护 MySQL、PostgreSQL、H2 初始化 SQL；MySQL 表不写死 `utf8mb4_unicode_ci`，沿用数据库默认 collation，避免与维度建模表比较时出现 collation 混用。已有环境需要同步提供增量迁移 SQL。
7. 后端遵循 `AGENTS.md`，前端遵循 `yak-ops-ui/FRONTEND_RULES.md`；复杂 SQL 放在 DAO/Mapper 层，分页使用 MyBatis-Plus `Page` 与 `PageInfo`。

---

## 2. V1 能力基线

| 领域 | 已实现 | 当前限制（相对 DataWorks） |
| --- | --- | --- |
| 目标与元数据 | 按表配置列出已发布模型、字段数、规则/监控覆盖数；表详情含规则管理/质量监控 Tab | 无质量报告 Tab；表列表无“未配置/未启用/我负责的”快捷筛选 |
| 规则模板 | 9 个内置模板：表行数固定值/大于 0、空值行数固定值/必须为 0、重复值行数固定值/必须为 0、数值范围、枚举值、自定义 SQL | 模板数量少；无正则/格式/新鲜度/占比/唯一值个数/汇总/平均等常用模板；不支持批量模板配置 |
| 规则 | 规则 CRUD、批量启停、按模板/范围/强弱/维度/启用/监控/关联状态筛选；规则可独立于监控存在 | 规则列表无全局“新建规则”入口；无标签、无规则级操作日志入口；阈值只支持固定值比较，无可视化编辑 ORANGE 阈值 |
| 质量监控 | CRUD、已有/新建规则、WHERE 数据范围、阻塞/告警策略、通知组、隐藏执行工作流；V2.0 已移除监控侧触发方式与调度节点绑定 | WHERE 和自定义 SQL 静态，不能按业务日期过滤分区；无对比数据集；无按接收人告警订阅；无标签/批量转交；无测试运行弹窗和业务日期选择 |
| 调度联动 | 工作流中显式编排 `DATA_QUALITY` 任务节点执行监控；手动测试运行；隐藏工作流仅用于测试运行 | 不再支持从监控配置绑定生产节点；调度编排、Worker 分配和失败传播全部由工作流任务节点承担（V2.0 已实现） |
| Worker 执行 | 聚合 SQL、RED/ORANGE/NORMAL 阈值判定、START/FINAL 上报、任务取消、数据源打开/SQL 失败标记 CHECK_FAILED | 无法按日期变量动态生成 SQL；缺少更多模板的 SQL 编译 |
| 运行记录与详情 | 规则视角/监控视角列表、执行详情、单规则本次结果、历史运行、原始任务日志 | 无问题处理状态与处理记录；结构化检测结果展示较弱；无告警发送结果展示 |
| 概览 | 规则/监控/执行计数、最近执行与最近问题 | 无表通过率、维度通过率、强/弱问题统计、趋势、TOP 问题表/负责人、配置覆盖率分析 |
| 模型扩展 | 快照冻结目标表与规则配置 | 快照未包含业务日期；规则执行行在终态写入时整体删除重建，不利于挂接持久处理记录；未保存规则责任人快照 |

---

## 3. 功能差距与优先级

| 能力 | DataWorks 参考 | V1 现状 | 规划 |
| --- | --- | --- | --- |
| 数据范围日期变量 | WHERE/过滤条件支持业务日期变量，分区表增量监控 | 不支持 | **V1.1** |
| 测试运行 | 弹窗选择调度时间后测试运行 | 一键立即运行，固定当天 | **V1.1** |
| 基础模板丰富度 | 93 个系统模板 | 9 个 | **V1.1** 先补约 5 个高频聚合模板；后续按需扩展，不做全量 |
| 问题处理闭环 | 运行详情“问题处理/问题数据处理”，处理人/时间/类型/内容，列表按处理状态筛选 | 无 | **V1.1** |
| 执行详情 | 检测项/实测结果/参照/差异/状态、原始日志 | 有原始字段，展示不完整 | **V1.1** 展示增强 |
| 质量大盘 | 表/维度通过率、强/弱规则异常、趋势、TOP 问题表/负责人、配置分析 | 仅基础计数 | **V1.2** |
| 表质量报告 Tab | 单表昨日/前日报告、维度分析、字段矩阵 | 无 | **V1.2** 先做基础报表；矩阵/报告模板后置 |
| 真实阻塞 | 强规则红色异常可阻塞下游任务 | 只记录处置状态 | **V2.0**，复用原生工作流任务依赖与 Worker 失败退出码 |
| 按模板批量配置 | 3 步向导批量给多表生成规则 | 无 | **V2.1**，首期只支持表级模板 |
| 标签/批量运维 | 规则/监控标签、批量编辑标签、批量转交/删除 | 无 | **V2.1** 标签；转交按需后置 |
| 更多校验模板 | 正则/格式/新鲜度等 | 无 | **V2.1** 正则与新鲜度；其余按需 |
| 对比数据集与对比模板 | 添加对比数据集，表行数/自定义 SQL 对比差值/百分比 | 无 | **V2.2** |
| 周期/波动阈值 | 1/7/30 天差值、波动率、平均值波动率、动态阈值 | 仅固定阈值 | **V2.2** 先做固定周期差值与比率；动态阈值后置 |
| 问题数据保留 | 将问题数据行写入问题数据表 | 无 | 暂不排期，需单独评估数据量、权限与敏感信息 |
| 告警订阅增强 | 按订阅方式+接收人的多渠道订阅、去噪、值班 | 通过通知组统一发送 | 通知组满足基础告警；接收人级订阅、去噪/值班暂不排期 |
| 报告模板/周期发送 | 企业版报告模板与定时发送 | 无 | 暂不排期 |
| AI 生成规则/智能分析 | Data Agent 能力 | 无 | 明确不在当前规划内 |
| 自定义模板 | 自定义模板类目与模板 | 仅代码定义的内置模板 | 暂不排期，内置模板按需扩展 |
| 多字段唯一/表大小/分组指标 | 对应模板 | 无 | 按实际需求再补 |

---

## 4. 迭代总览

| 迭代 | 主题 | 主要交付 | 涉及表结构 | 粗略工作量 |
| --- | --- | --- | --- | --- |
| **V1.1** | 基础体验与问题处理闭环 | 日期变量、业务日期测试运行、常用模板、执行详情增强、问题处理 | 小：规则执行加处理状态；新增问题处理表 | 5–7 人日 |
| **V1.2** | 质量运营大盘与单表报告 | 质量大盘指标/趋势/配置分析、单表质量报告 Tab、按表筛选 | 小：规则执行保存责任人快照 | 6–9 人日 |
| **V2.0** | 调度联动与真实阻塞 | DATA_QUALITY 工作流任务节点、Monitor 阻塞开关、Worker 命中阻塞策略失败退出 | 小：监控表新增 `block_enforcement_enabled` | 4–6 人日 |
| **V2.1** | 规模化配置与基础运维 | 按模板批量生成规则（表级）、规则/监控标签、正则/新鲜度模板 | 中：标签及关联表；无主链路大改 | 7–10 人日 |
| **V2.2** | 对比数据集与周期阈值 | 对比数据集与对比类模板、固定周期差值与比率 | 中：对比数据集表、阈值模式、基准指标快照 | 8–12 人日 |

> 工作量为单人开发的粗略估算，不含完整浏览器 E2E 与真实 MySQL/PostgreSQL 环境联调；每个迭代内部先做单元/DAO/前端检查，再做手工闭环验证。

---

## 5. V1.1 基础体验与问题处理闭环（P0）

目标：让 V1 的闭环在真实分区模型上可用，并补齐“发现问题后如何处理”和每次运行的证据展示。该阶段不触碰调度引擎核心逻辑，风险最低、收益最高。

### 5.1 业务日期变量与测试运行

**问题**：当前 `where_clause` 和自定义 SQL 是静态文本，虽然执行记录保存了 `business_date`，但 SQL 无法按业务日期过滤分区；手动运行固定使用当天，也不符合 T+1 任务的业务日期习惯。

**变量约定**（同时适用于监控 `where_clause` 和 `CUSTOM_SQL`）：

| 写法 | 含义 | 示例（businessDate=2026-12-21） |
| --- | --- | --- |
| `${bizdate}` | 业务日期，`yyyyMMdd` | `20261221` |
| `${bizdate-1}` / `${bizdate+1}` | 业务日期偏移 N 天，`yyyyMMdd` | `20261220` / `20261222` |
| `${bizdate:yyyy-MM-dd}` | 指定格式；支持 `yyyyMMdd`、`yyyy-MM`、`yyyy-MM-dd`、`yyyy/MM/dd` | `2026-12-21` |
| `${bizdate-1:yyyy-MM-dd}` | 偏移 + 格式 | `2026-12-20` |

**实现要点**：

- 执行快照根节点新增 `businessDate`（`yyyy-MM-dd`，字符串），由 `DataQualityMonitorExecutionServiceImpl` 从执行记录/触发参数写入。注意当前有两个快照构造入口：`DataQualityMonitorExecutionServiceImpl.buildSnapshot`（真实执行）和 `DataQualityRuleSupport.buildSkeletonSnapshot`（创建/更新监控时生成的隐藏任务骨架），两处需保持字段一致，否则骨架校验或覆盖行为会出现差异。
- `DataQualityParameters` 增加 `businessDate`；`DataQualitySqlCompiler` 在编译 `where_clause` 与自定义 SQL 前统一解析日期变量，并把解析结果再做只读单语句安全校验；持久化的 `executed_sql` 为解析后的 SQL，便于审计和排查。`DataQualityParameters.checkParameters()` 已有编译探测逻辑，若配置了日期变量但 `businessDate` 缺失或格式非法应直接判定配置无效；快照生成侧必须始终写入合法日期。
- 变量解析只接受白名单语法和格式，日期值由服务端按业务日期生成，不拼接用户输入；未知变量、非法格式、超出范围的偏移在规则/监控保存时的编译探测中直接拒绝。`DataQualityRuleSupport.validateWhereClause` 和自定义 SQL 的编译探测需使用固定的合法探测日期，避免保存阶段因缺少运行日期而误判。
- `POST /projects/{projectCode}/data-quality/monitors/{id}/run` 增加简单查询参数 `businessDate`（`yyyy-MM-dd`，可选，缺省沿用当前行为为当天），按 AGENTS.md 优先 `@RequestParam` 直接接收，不为此单字段请求新建 DTO。Service 签名增加 `LocalDate businessDate`，生成快照和写入执行记录使用同一日期。
- 前端“测试运行”从列表直接触发改为弹窗：展示监控名称、数据范围、已启用规则数、业务日期选择（默认前一天，对齐 DataWorks T+1 习惯），确认后触发；运行列表与执行详情展示业务日期。
- 监控编辑页数据范围输入框、自定义 SQL 表单项增加可用变量提示与示例。
- 测试：SQL 编译器覆盖变量替换、偏移/格式、未知变量拒绝、嵌入 SQL 后安全检查、MySQL/PostgreSQL/H2/Doris 方言编译；服务层两个快照入口都断言 `businessDate` 存在且一致；运行时 H2 集成用例验证按 `${bizdate}` 过滤后的行数结果。

**验收**：

- 分区模型配置 `stat_date = '${bizdate:yyyy-MM-dd}'` 后，生产触发和手动测试均按所选业务日期执行。
- 非法变量在保存配置时失败，不会等到 Worker 运行时才报错。
- 测试运行弹窗选择的历史业务日期在运行记录、详情和快照中一致。

### 5.2 常用基础模板扩充

在现有 9 个模板基础上补齐高频、跨方言稳定的聚合模板（仍为内置代码模板，规则编辑器由模板元数据自动渲染）：

| 模板 code | 名称 | 分类 | 质量维度 | 范围 | 指标 |
| --- | --- | --- | --- | --- | --- |
| `COLUMN_NULL_RATIO_FIXED` | 空值占比-固定值 | 空值校验 | 完整性 | 字段级 | 空值行数 / 总行数，取值 0–1 |
| `COLUMN_DUPLICATE_RATIO_FIXED` | 重复值占比-固定值 | 重复值校验 | 唯一性 | 字段级 |（非空行数 - 去重非空个数）/ 非空行数，取值 0–1 |
| `COLUMN_UNIQUE_COUNT_FIXED` | 唯一值个数-固定值 | 唯一性校验 | 唯一性 | 字段级 | `COUNT(DISTINCT col)` |
| `COLUMN_SUM_FIXED` | 字段汇总值-固定值 | 指标统计 | 准确性 | 字段级 | 非空值 `SUM(col)` |
| `COLUMN_AVG_FIXED` | 字段平均值-固定值 | 指标统计 | 准确性 | 字段级 | 非空值 `AVG(col)` |

**实现要点**：

- 比率类 SQL 对除零做保护（表为空或分母为 0 时返回 0），并在模板描述和阈值提示中明确“0.1 表示 10%”。
- 模板元数据补充分类展示即可；“比较方式”“基准周期”等留给 V2.2，不在本阶段引入。
- `DataQualityTemplateCatalog`、`DataQualitySqlCompiler`、规则列表筛选和模板页面自动获得新模板；新增对应编译和评估单测。
- 不为了接近 93 个而批量造模板；后续模板由真实需求驱动，并先在 `docs/data-quality` 中记录口径。

### 5.3 执行详情与证据展示增强

不新增核心表结构，复用现有 `thresholds_json`、`threshold_summary`、`metric_value`、`result_message`、`executed_sql`：

- 执行详情“本次运行记录”增加结构化结果区：检测项（模板/字段）、实测结果、阈值参照、结果说明、状态；展示该规则命中的阈值与配置的全部阈值。
- 当前规则信息区展示执行 SQL（可展开/复制）和 Worker 错误信息；原始日志 Tab 打开时自动加载并可刷新任务日志。
- 运行记录列表保留维度、范围、模板、重要程度、校验状态、问题处置等筛选，并为后续处理状态筛选预留位置（V1.1 同步实现）。

### 5.4 问题处理闭环

**数据模型**：

- 通用枚举新增 `DataQualityHandleStatus`：`NONE`（通过/无需处理）、`UNHANDLED`（未处理）、`HANDLED`（已处理）。
- `t_yak_ops_quality_rule_execution` 增加 `handle_status VARCHAR(20) NOT NULL DEFAULT 'NONE'`，建议索引 `(project_code, handle_status)`；三套初始化 SQL 同步，并给出已有环境的 `ALTER TABLE` 迁移说明。
- 新增 `t_yak_ops_quality_issue_handling`：
  - `id`、`project_code`、`execution_id`、`rule_execution_id`、`rule_id`；
  - `handling_type`（默认 `COMMENT`，对应“填写处理意见”）、`feedback_type`（可空）；
  - `content`（必填，最多 2000 字符）、`handler_name`、`handle_time`；
  - `create_time`；索引 `(project_code, rule_execution_id)`、`(project_code, execution_id)`。
- **关键兼容设计**：当前 FINAL 上报会 `deleteByExecutionId` 后批量插入规则执行行，重试或覆盖会丢失 `rule_execution_id` 以及未来挂接的处理记录。为避免依赖数据库方言的 `ON CONFLICT/ON DUPLICATE KEY` 语法，改为在 Service 层按 `(execution_id, rule_id)` 做应用级 upsert：查询已有行建立 `rule_id -> row` 映射；已有行按当前上报结果更新展示/结果字段并保持 `id`、`handle_status`、`create_time` 不变；新增规则插入新行；删除快照中不存在的旧行。建议补充索引/唯一约束 `(execution_id, rule_id)` 以确保同一次执行中每条规则只有一行。重复 FINAL 仍按现有幂等逻辑直接返回，不触发更新。

**状态规则**：

- START 占位规则行：`NONE`。
- FINAL 写入时，规则结果为 `ORANGE / RED / CHECK_FAILED` 时新建行为 `UNHANDLED`；`PASSED / NOT_RUN` 为 `NONE`。同一 execution 的重放/覆盖不把已处理行重置为未处理（已有行的 `handle_status` 只在非终态占位行首次变为问题时设置）。
- 规则执行被取消、执行 `FAILED` 或 `finalizeUnreported` 补偿产生的 `CHECK_FAILED` 行同样进入 `UNHANDLED`，允许人工处理说明；需要同步修改 `finalizeUnreported` 中的占位行更新路径，不能只处理 FINAL 分支。
- 触发阶段就已失败的 execution（如隐藏工作流不在线、无可用执行人）没有规则执行行，不创建处理记录入口；执行详情说明失败原因即可。

**API**：

- `POST /projects/{projectCode}/data-quality/rule-executions/{id}/handling`：请求体 `DataQualityIssueHandlingRequest`（`handlingType` 可选、`feedbackType` 可选、`content` 必填）。校验规则执行属于当前项目且存在质量问题（PASSED/NOT_RUN 拒绝）；插入处理记录，将规则执行行置为 `HANDLED`；返回更新后的规则执行 VO；记录审计 `DATA_QUALITY_ISSUE_HANDLE`。
- `GET /projects/{projectCode}/data-quality/rule-executions/{id}/handling`：返回处理记录列表（按处理时间倒序）。
- `/rule-executions` 响应增加 `handleStatus`、`handlingCount`、最近处理信息，并支持 `handleStatus` 过滤；执行详情中包含每条规则的 `handleStatus` 与处理记录（或提供按规则查询接口供详情页按需加载）。
- 执行列表/详情返回未处理规则数，监控视角可显示“未处理 N / 共 M 条问题规则”，并支持 `hasUnhandledIssue` 过滤（实现方式可用 EXISTS 子查询，避免在内存过滤）。

**前端**：

- 执行详情增加“问题处理”区域/Tab：展示当前规则的处理状态、处理记录表（处理人、处理时间、处理类型、反馈类型、处理内容）和填写处理意见表单；非问题规则禁用提交并提示原因。
- 运行记录（规则视角）增加处理状态列与筛选项；监控视角显示处理状态汇总；处理成功后刷新详情与列表缓存。
- 规则/监控的“操作日志”入口可作为详情抽屉中的轻量链接复用现有审计页面，不新建日志体系。

**测试**：

- 服务层：FINAL 上报为问题规则设置 `UNHANDLED`；重复 FINAL 不重置已处理状态；应用级 upsert 保留 `rule_execution_id` 和处理记录；取消/`finalizeUnreported` 产生的 `CHECK_FAILED` 行同样为 `UNHANDLED`；处理接口校验跨项目、非问题规则拒绝、记录写入与状态变更；审计注解生效。
- DAO H2：处理记录查询、`handle_status` 过滤、未处理计数。
- 前端：类型检查、lint、构建；手工验证处理流程。

### 5.5 入口与文案修正

- 规则列表增加“新建规则”入口：跳转“按表配置”选择已发布模型后再创建（对齐 DataWorks 流程，避免脱离模型随意建规则）。
- 监控编辑页阻塞策略旁明确说明真实阻塞的生效方式：通过工作流中的数据质量节点执行该监控才可能阻断下游（见第 7 节）；V2.0 增加显式启用开关，未开启时仅记录问题处置状态。
- 不修改默认阻塞策略值（仍为 `STRONG:RED`），由 V2.0 的显式启用开关控制真实生效。

---

## 6. V1.2 质量运营大盘与单表报告（P1）

目标：让质量结果对开发和运维“看得见、能下钻”，对齐 DataWorks 质量大盘的核心指标和单表质量报告，但不做报告模板/定时发送。

### 6.1 指标口径

所有统计基于平台库内的执行/规则执行记录，不查询目标数据源；统计窗口按业务日期过滤（默认最近 7 个业务日，支持今日/昨日/近 7 天/自定义区间与数据源筛选），每个规则在窗口内取最近一次已完成执行结果作为该规则当前结果。

**“已完成结果”的确定口径**（避免把占位行算入统计）：

- 只统计终态 execution：`execution_status IN ('SUCCESS', 'FAILED', 'CANCELED')`，且规则执行行 `check_result IN ('PASSED', 'ORANGE', 'RED', 'CHECK_FAILED')`，排除 START 占位的 `RUNNING` 行和 `NOT_RUN` 行。
- 同一规则多次完成时，按 `COALESCE(re.finished_at, re.create_time) DESC, re.id DESC` 取窗口内最新一行；时间统一按平台记录时间，不在 SQL 中混用业务日期和完成时间做排序。
- `FAILED`/`CANCELED` 但已生成 `CHECK_FAILED` 规则行的执行视为有问题的已完成结果（能定位到具体规则）；隐藏工作流都未触发的 execution（没有规则行）只体现在执行失败统计，不进入规则/表通过率。
- 统计按 `rule_id` 聚合最新规则结果；规则若关联多个监控，不重复按监控计数（如需监控维度统计，另在监控列表展示）。

| 指标 | 口径 |
| --- | --- |
| 已发布模型数 / 已配置模型数 / 配置覆盖率 | 已发布模型中有至少一条质量规则（或启用规则，分别展示）的模型占比 |
| 已检测模型表数 | 统计窗口内至少有一条已完成规则结果的模型表数 |
| 问题规则 / 问题模型表 | 最近结果为 `RED / ORANGE / CHECK_FAILED` 的规则；包含问题规则的模型表为问题表 |
| 模型表通过率 | `(已检测模型表数 - 问题模型表数) / 已检测模型表数`，无检测数据时显示 `-` |
| 维度通过率 | 按 6 个质量维度（+自定义）统计最近结果为 `PASSED` 的规则数 / 该维度已检测规则数 |
| 强规则/弱规则问题数 | 最近问题规则按 `severity` 与 `RED / ORANGE / CHECK_FAILED` 分组的数量 |
| 趋势分析 | 窗口内按业务日期或完成日期聚合的执行结果/规则结果数量，按状态堆叠（首期按天，不做按小时）；需明确趋势使用业务日期，避免与执行时间语义混淆 |
| TOP 问题表 | 窗口内问题规则数最多的模型表，展示表、数据源/库、问题规则数、强规则问题数 |
| TOP 问题负责人 | 按规则责任人（冻结在规则执行的 owner 快照，缺失时回退到当前规则 owner/创建人）聚合问题规则数、阻塞规则数、已检测规则数 |
| 配置分析 | 未配置规则模型数；未启用规则模型数；未配置监控模型数（有启用规则但没有任何质量监控关联这些规则）；告警缺失监控数（配置了非空告警策略但 `alert_group_id` 为空/无有效通知组） |

> 统计口径需要在实现前用真实样例数据再核对一次，尤其是“最近一次结果”的窗口归属和模型/负责人归属。另需注意 V1 默认告警策略为全部组合而通知组可为空，配置分析可能集中暴露大量“告警缺失”监控；指标先按实际配置统计，是否调整默认告警策略/默认通知组由产品确认并在页面给出说明。

### 6.2 数据与接口

- 规则执行补充**责任人快照**：执行快照的规则节点写入 `owner`（来自规则 `owner_name`；为空时按规则/监控既有兜底文案），`t_yak_ops_quality_rule_execution` 增加 `owner_name` 列；FINAL 写入时保存，避免负责人变更后历史 TOP 统计漂移；迁移时历史行可按规则当前责任人回填并记录回填口径。两个快照构造入口（`DataQualityMonitorExecutionServiceImpl.buildSnapshot` 与 `DataQualityRuleSupport.buildSkeletonSnapshot`）都要写入该字段。
- 在 DAO 层新增聚合查询（可新建 `QualityAnalyticsMapper` + `QualityAnalyticsDao`/Impl，沿用 Mapper XML + DAO 规范），显式带 `project_code` 条件；凡查询 JOIN 维度建模表（如配置分析统计已发布模型）需显式 `project_code` 条件并处理多租户拦截器（沿用现有 `QualityMetadataMapper`/`QualityRuleMapper` 的 `@InterceptorIgnore(tenantLine = "1")` 做法），避免再次出现建模表租户拦截器报错。使用可移植 SQL（窗口函数或按 `rule_id`/`business_date` 取最大完成时间/ID 的子查询需在 MySQL 8、PostgreSQL、H2 上验证）；禁止在 Service 中拼 SQL 或在内存中扫描全部记录。
- 检查现有索引，必要时补充组合索引：执行表 `(project_code, business_date, execution_status)`、`(project_code, dimension_table_id, business_date)`；规则执行表 `(project_code, quality_dimension, check_result, create_time)`、`(project_code, rule_id, create_time)` 已有，需用 EXPLAIN 验证窗口查询计划；所有查询必须限定时间窗口。
- 扩展 `GET /projects/{projectCode}/data-quality/overview`，支持 `datasourceId`、`startDate`、`endDate`（业务日期区间，默认最近 7 天；前端提供日期预设与自定义区间）和 `dimensionTableId`（单表报告复用），返回：
  - 配置/检测/问题/通过率指标；
  - 维度通过率列表；
  - 趋势序列；
  - TOP 问题表（限制 N，如 10）、TOP 问题负责人（限制 N）；
  - 配置分析汇总指标 + 前 N 条问题模型（避免一次返回全量已发布模型导致大响应）。
  配置分析的完整明细分页查询复用按表配置列表的过滤能力（例如 `/tables` 支持 `unconfiguredOnly`、`unenabledRuleOnly`、`owner=me` 等参数，返回 `PageInfo<DataQualityTableVO>`），不另造全量列表接口。
- 新增单表统计查询（可复用同一 DAO 方法带 `dimensionTableId` 过滤），供表详情“质量报告”Tab 使用；不新增重复统计逻辑。

### 6.3 前端

- 质量概览页重做：顶部数据源 + 日期筛选（URL 参数驱动）、关键指标卡、维度通过率条/环形图、趋势图（使用项目现有 ECharts 依赖）、TOP 问题表/负责人表格、配置分析表；支持下钻：
  - 未配置规则/未启用规则/未配置监控 → 按表配置列表对应筛选；
  - 问题规则/强规则问题 → 运行记录/规则列表对应筛选；
  - TOP 表 → 表质量详情。
- 按表配置列表增加快捷筛选：未配置规则、未启用规则、我负责的。后端 `GET /tables` 增加相应过滤参数；“我负责的”按建模表 `director` 与当前登录用户匹配，实现前先确认 `director` 在生产数据中存的是用户名还是用户 ID（若历史数据口径不一致，先按用户名匹配并在文档记录口径，数据异常单独治理）。
- 表质量详情增加第三个 Tab“质量报告”：日期选择（昨日/前日/近 7 天）、单表通过率、维度通过率、问题规则列表/趋势；字段维度矩阵首期不做。

### 6.4 验收

- 大盘指标与运行记录中同一时间窗口的明细抽查一致；空数据/全部通过/全部失败均有明确展示。
- 查询有界窗口且无全表加载；H2 DAO 测试覆盖最新结果、问题表、维度通过率、调度/告警缺失和单表过滤。
- 页面所有筛选进入 URL，刷新/复制链接可恢复；类型检查、lint、构建通过。

---

## 7. V2.0 调度联动与真实阻塞（P1，已实现）

目标：把 `blockPolicy` 从“只记录处置状态”升级为**真正阻断下游任务**，对齐 DataWorks 强规则阻塞的核心语义。实现上复用成熟的工作流任务依赖、失败传播和 Worker 任务执行能力：在用户工作流中显式编排 `DATA_QUALITY` 任务节点，由 Worker 根据阻塞策略以失败状态退出，原生调度器负责阻断下游，不新增门禁表、生命周期挂起或恢复扫描器。

### 7.1 生效方式与行为

- 工作流中新增 `DATA_QUALITY` 任务节点，选择已有的质量监控。节点参数只保存 `{"monitorId": N}` 这一最小引用；任务实际执行时由 Master 冻结并展开该监控的完整执行快照。
- Master 在任务派发时解析节点：
  - 若 prepare 参数中已有 `qualityExecutionNo`（手动测试、隐藏执行工作流等既有链路），直接加载对应 execution 快照，原有行为不变；
  - 否则当任务参数是无目标配置的最小引用节点时，调用 `prepareWorkflowTaskExecution` 创建 `WORKFLOW_TASK` 执行记录：以工作流实例调度时间为业务日期，写入任务实例 ID / 工作流实例 ID，冻结已发布模型、启用的规则、策略以及 `enforceBlocking`（取自监控 `block_enforcement_enabled`，默认 `false`）；随后注入快照和 `qualityExecutionNo` prepare 参数；
  - 同一任务实例重复派发时复用仍处于 `WAITING/RUNNING` 的执行记录；任务终态后重试会创建新的执行记录。
- Worker 执行该快照：按原有流程上报 START，执行所有启用规则并先投递 FINAL 报告（质量结果、问题处置、告警逻辑不变）；随后若 `enforceBlocking=true` 且任一规则结果的 `{severity}:{checkResult}` 命中 `blockPolicy`（例如 `STRONG:RED`），设置失败退出码，否则成功退出。
- 原生调度器收到任务失败后按工作流失败策略阻断下游任务并结束/失败工作流；通过时下游正常推进。任务重试会重新执行质量检查，修复数据后可通过。
- 触发准备失败（监控不存在、模型未发布、数据源失效、规则缺失等）会使任务派发/执行失败，不会静默放行；Worker 初始化失败、最终报告投递失败同样按任务失败处理。
- 质量监控不再配置触发方式和调度节点绑定：监控只定义检查目标、规则和处置策略，真正的定时/生产调度由工作流编排负责。手动测试运行保持非阻塞语义；隐藏执行工作流仅用于测试运行且快照固定 `enforceBlocking=false`。**真实阻塞只通过工作流中的 `DATA_QUALITY` 节点生效**。
- 存量监控默认 `block_enforcement_enabled=false`，避免 V1 默认 `blockPolicy=["STRONG:RED"]` 在升级后意外阻断任务；用户需要在监控编辑页显式开启后，再把该监控编排进工作流节点。

### 7.2 实现要点

- 监控表新增 `block_enforcement_enabled` 布尔列（MySQL/PostgreSQL/H2 初始化 SQL 同步，默认 `false`，迁移见 [v2.0-migration.md](./v2.0-migration.md)）；监控请求/VO/编辑页增加“启用真实阻塞”开关并说明生效方式。
- 移除监控表的触发方式字段、调度节点绑定关系表和 `/monitor-trigger-nodes` 接口，监控编辑页不再提供触发方式/节点选择；定时/生产调度统一由工作流中的 `DATA_QUALITY` 任务节点承载，按工作流任务配置调度到对应 Worker；监控自身的 Worker 分组仅用于手动测试运行。
- 触发类型枚举新增 `WORKFLOW_TASK`；执行记录写入 `task_instance_id` 并关联工作流/任务编码，支持任务实例幂等复用和 `finalizeUnreported` 补偿。
- `DataQualityParameters` 对最小引用参数放行保存校验（`monitorId` 必填、无目标/规则快照时视为 reference-only），但 Worker `init()` 必须拒绝 reference-only 参数，防止节点被直接执行。
- `TaskExecutionContextFactory` 负责最小节点到完整快照的解析与执行创建；原隐藏工作流、手动运行的快照路径保持不变。
- 前端将 `DATA_QUALITY` 从隐藏任务类型移出，新增任务节点编辑器（选择质量监控并展示模型、启用规则数、真实阻塞状态）；监控编辑页增加开关，执行列表/详情展示 `WORKFLOW_TASK` 触发标签。

### 7.3 验证与边界

- Worker 单测：命中阻塞策略时先成功投递 FINAL 再返回失败退出码；未启用阻塞或策略不匹配时成功退出；reference-only 参数初始化失败。
- Service 单测：工作流任务执行记录冻结 `enforceBlocking` 与业务日期、写入任务实例信息；同一任务实例活跃执行复用。
- 前端：类型检查、lint、格式化和构建通过。
- 边界：工作流中任务超时由普通任务超时配置与 Worker 查询超时（默认 300 秒，可配置上限 3600 秒）控制；多监控串联/并行时按工作流拓扑和各自失败策略传播；不新增调度器生命周期内部门禁状态，也不改变现有工作流引擎语义。

---

## 8. V2.1 规模化配置与基础运维（P2）

目标：减少逐表建规则的重复劳动，并补充标签组织与两类高频校验模板。

### 8.1 按模板批量配置（首期表级模板，已实现）

流程参照 DataWorks 3 步向导：

1. **规则设定**：选择内置模板（首期只开放表级模板）、规则名称后缀、描述、质量维度、强弱、阈值/参数、默认启用状态；名称自动生成为 `{模型表名}_{模板名}{后缀}`，可预览。
2. **选择模型**：从已发布模型列表批量勾选，支持关键字/数据源/“未配置该模板”/“未启用规则”等筛选，展示每张表“此模板已配置”状态；字段级模板因为需要逐表选字段，首期不开放，后续单独设计表-字段选择交互。
3. **生成确认**：预览将要生成的规则，标记已存在冲突（按 `模型 + 模板 + 字段` 判重，表级模板字段为空）；确认后在事务中批量创建，已存在项按跳过处理，返回 `created / skipped` 摘要并记录审计，不覆盖用户已有规则；任一模型校验失败则整批拒绝并返回错误明细，避免部分写入。

接口建议：

- `POST /projects/{projectCode}/data-quality/rules/batch-generate`，请求 DTO 包含 `templateCode`、`nameSuffix`、`description`、`qualityDimension`、`severity`、`thresholds`、`params`、`enabled`、`dimensionTableIds`。
- 校验复用 `DataQualityRuleSupport` 的单模板校验逻辑，逐模型检查已发布、表级模板无需字段、模板/参数/阈值与 SQL 编译通过；全部校验通过后统一写入，任何模型校验失败整批拒绝，避免部分成功造成难以排查。模板库列表中字段级模板的“配置监控规则”入口应禁用或提示“暂不支持批量配置字段级模板”，避免进入向导后才失败。
- 批量生成规则的操作日志可使用新的批量审计类型或逐规则记录，保证可追溯。

前端：模板库行操作增加“配置监控规则”进入向导，或提供独立路由 `/data-quality/rules/batch`；步骤状态与选择列表由组件状态管理，生成后跳转规则列表并带上模板/表筛选。监控关联不在首期批量向导中自动创建，保持规则资产与监控解耦，用户按需在表详情/监控页关联。

实现补充：接口已落地为 `POST /rules/batch-generate`，单次最多选择 200 个模型；响应为 `Map` 摘要（`createdCount`、`skippedCount`、`created`、`skipped`），新增审计类型 `DATA_QUALITY_RULE_BATCH_GENERATE`。前端提供 `/data-quality/rules/batch` 三步向导，模板库行操作进入并按 `templateCode` 预选模板；规则设定/阈值/参数控件抽取到 `rules/rule-template-fields.tsx` 与单条规则编辑器复用。

### 8.2 标签与批量运维（已实现）

- 新增质量标签表结构（项目隔离）：
  - `t_yak_ops_quality_tag`：`project_code`、`tag_name`、`color`（可选），唯一 `(project_code, tag_name)`；
  - `t_yak_ops_quality_rule_tag`：`project_code`、`rule_id`、`tag_id`，唯一 `(rule_id, tag_id)`；
  - `t_yak_ops_quality_monitor_tag`：`project_code`、`monitor_id`、`tag_id`，唯一 `(monitor_id, tag_id)`。
- 接口：标签列表/创建/删除（项目内，复杂请求可用 DTO）；规则/监控批量设置或移除标签；规则列表、监控列表支持按标签过滤；规则/监控 VO 返回标签。标签创建/删除及规则/监控标签变更按 AGENTS.md 记录审计日志（新增对应 `AuditType`），校验所有规则/监控属于当前项目；删除标签时在同一事务中清理关联并保留其他标签。
- 前端：规则/监控列表增加标签列、“-编辑标签”内联弹窗、标签筛选；规则批量操作支持批量启用/停用（已有）和批量编辑标签；监控批量删除/转交暂不做，按实际运维需求再补。
- 运行记录展示规则当前标签或监控标签，可按标签过滤；历史证据仍以规则/监控快照为准，标签变更不重写历史执行结果。规则/监控删除后历史运行记录仍可展示，但标签以当前规则/监控关联为准（不冻结标签快照）。
- 标签表与关联表同样同步三套 SQL、遵守 collation 约定，并补充索引与权限校验；批量标签更新需在 Service 层事务内完成，避免部分成功。
- 实现补充：新增 `/tags`（列表/创建/删除）、`/rules/batch-tags`、`/monitors/batch-tags`；规则/监控列表支持 `tagId` 过滤并返回当前标签，运行记录（规则视角与质量监控视角）返回规则/监控标签并支持 `tagId` 过滤；新增审计类型 `DATA_QUALITY_TAG_CREATE/DELETE`、`DATA_QUALITY_RULE_TAG_UPDATE`、`DATA_QUALITY_MONITOR_TAG_UPDATE`；前端提供标签管理弹窗、单条/批量标签编辑弹窗与标签筛选，规则列表支持批量启停及批量标签编辑。迁移脚本见 [v2.1-migration.md](./v2.1-migration.md)。

### 8.3 模板深化：正则校验与数据新鲜度（已实现）

- `COLUMN_REGEX_CHECK`（字段级、有效性）：参数 `pattern`，对非空值做正则匹配，统计不匹配行数；仅在配置校验阶段支持的数据库类型上允许保存（首期明确列出 MySQL/PostgreSQL/Doris/StarRocks/H2 等），按方言生成对应 SQL，正则字面量做安全转义；不支持的 DbType 在规则/监控保存时拒绝并提示。
- `COLUMN_FRESHNESS_MINUTES`（字段级、时效性）：参数为时间字段（复用规则字段选择），指标为“当前数据库时间 − 字段最大值”的分钟数；按支持的方言编译，空表/全空返回 CHECK_FAILED 或明确指标错误；阈值默认如正常 `<= 1440`、红色 `> 1440`，可由用户修改。
- 补充约束：正则模板需要字段类型为字符串/可隐式转字符串，且不同方言的 `REGEXP`/`~`/`RLIKE` 语法和字面量转义差异必须在方言测试中覆盖；不支持的 DbType 或非字符串字段给出明确校验错误。新鲜度模板依赖数据库当前时间，需在界面/文档注明数据库时区假设，避免与平台时区不一致造成误判；空表/全空/字段类型不支持时返回 CHECK_FAILED 并写入清晰错误信息。
- 两类模板都仍是在 Worker 执行的只读聚合 SQL；模板页/规则编辑器由元数据驱动，新增编译与评估测试。
- 实现补充：`COLUMN_REGEX_CHECK` 仅允许 `CHAR/VARCHAR/STRING/TEXT` 字段，支持 MySQL/PostgreSQL/Doris/StarRocks/OceanBase/H2/Redshift，MySQL 系使用 `NOT REGEXP` 并处理反斜杠字面量转义，PostgreSQL/Redshift 使用 `!~`，H2 使用 `NOT REGEXP`；`COLUMN_FRESHNESS_MINUTES` 仅允许 `DATE/DATETIME/TIMESTAMP` 字段，MySQL 系使用 `TIMESTAMPDIFF(MINUTE, MAX(col), NOW())`，PostgreSQL/Redshift 使用 `EXTRACT(EPOCH FROM ...)/60.0`，H2 使用 `DATEDIFF('MINUTE', ...)`，空表/字段全空返回空指标并按 CHECK_FAILED 处理；模板描述和规则编辑器已注明类型限制及数据库时区假设。相关编译、字段类型校验和 H2 执行测试已补充。

---

## 9. V2.2 对比数据集与周期阈值（P2，已实现）

目标：支持 DataWorks 中价值较高但会扩展快照模型的高阶校验：跨已发布模型的数据对比、以及基于历史结果的固定周期差值与比率。

### 9.1 对比数据集与对比类模板

- 新增 `t_yak_ops_quality_monitor_compare_dataset`：
  - `project_code`、`monitor_id`、`compare_name`、`dimension_table_id`（必须也是本项目已发布模型）、`filter_condition`、审计字段；
  - 唯一 `(monitor_id, compare_name)`；删除监控时级联清理。
- 解析与创建监控时沿用目标模型规则：只允许同项目已发布模型；首期要求对比模型与目标模型位于**同一数据源**（跨数据源对比需要 Worker 同时打开多个连接，后续再评估）。创建/更新监控时校验一次同数据源，但模型之后可能重新发布切换数据源，因此**触发执行时必须按最新发布重新校验目标与对比数据源仍一致**；不一致时在准备阶段直接失败并给出明确原因（不生成脏执行），不能把不同数据源的表拼到一条 SQL。
- 执行快照冻结对比模型的最新发布（publishId、数据源、库、表）、过滤条件；过滤条件支持与 V1.1 相同的 `${bizdate}` 日期变量（快照同时保留业务日期，Worker 编译时解析）。
- 监控请求 DTO 增加 `compareDatasets`；监控详情返回；前端监控编辑页增加“对比数据集”区块（添加/移除、表选择来自已发布模型、自定义名称、过滤条件），校验同数据源。
- 规则资产独立于监控，因此规则本身通过参数（例如 `compareDatasetName`）引用对比数据集的**自定义名称**；关联到监控时校验该监控存在同名数据集，不能隐式取第一个。监控上重命名/删除被规则引用的对比数据集时需校验并拒绝或明确提示影响。
- 快照根节点增加 `compareDatasets` 列表；`DataQualityParameters` 同步增加结构，Worker 新增对比指标编译：同一次规则执行在同一连接上执行目标数据范围与对比数据范围的聚合 SQL，再计算指标。目标侧沿用监控 WHERE 条件，对比侧使用对比数据集自己的 `filter_condition`；两侧都支持业务日期变量。规则结果上报 DTO `DataQualityRuleResultReport` 增加可选的 `compareMetricValue`、`compareSql` 字段，并确认 Master/Worker 协议版本兼容（滚动升级时旧 Master 忽略新字段或协议版本升级同步校验）；规则执行表新增对应列与 VO 字段保存证据，便于执行详情展示两条 SQL 与两个指标。
- 首批模板：
  - `TABLE_ROW_COUNT_COMPARE_DIFF`：目标行数 − 对比行数；
  - `TABLE_ROW_COUNT_COMPARE_RATIO`：`(目标行数 − 对比行数) / 对比行数`（对比行数为 0 时返回 CHECK_FAILED 并说明原因）；
- 对比类模板的快照校验必须保证监控已配置对应数据集，否则保存规则/监控时拒绝；执行准备阶段如果引用数据集缺失/模型未发布也必须明确失败。

### 9.2 固定周期差值与比率（历史基准）

- 规则表新增比较模式字段：`compare_mode`（`FIXED`、`PERIOD_DIFF`、`PERIOD_RATIO`，默认 `FIXED`）和 `baseline_days`（正整数，默认 1，最大如 90）；`thresholds_json` 仍保存针对最终比较指标的阈值，不改变阈值 JSON 结构。
- 模板元数据标记是否支持历史基准（首期覆盖行数、空值数、重复值数、唯一值个数等计数类聚合模板；比率/平均值等需明确语义后再开放）。
- 触发时 Master 解析基准：按同一 `project_code + rule_id` 与目标业务日期向前 `baseline_days` 天的**自然日**对应业务日期查询历史规则执行结果（排除当前执行），限定终态且 `metric_value` 为合法数值的结果，按完成时间/ID 倒序取最近一条；将 `baseline_value`、`baseline_date`、`baseline_missing` 冻结到规则快照。基准查询与目标仓库数据源无关，只读平台库，不放在 Worker。
- Worker 基于原始 metric 与快照中的 baseline 计算：
  - `PERIOD_DIFF`：`metric - baseline`；
  - `PERIOD_RATIO`：`(metric - baseline) / baseline`（要求 baseline 非 0，否则 CHECK_FAILED）；
  - 无基准数据时返回 `CHECK_FAILED` 并提示“缺少基准数据”，不拖垮同一监控的其他规则。
- `compare_mode`、`baseline_days`、基准信息需要同步进入 `DataQualityParameters.Rule` 与快照构建、`DataQualityMetricEvaluator` 计算逻辑、规则阈值摘要（阈值描述需体现“周期差值/比率”）以及执行详情展示。
- 规则执行记录保存可追溯证据：`metric_value` 保存最终参与阈值比较的值，新增 `raw_metric_value`、`baseline_value`、`baseline_date`（具体字段随实现补充），`result_message` 说明基准日期与计算方式；快照和执行详情展示基准信息。
- 前端规则编辑器增加“比较方式”（固定值 / 周期差值 / 周期比率）与基准天数，仅在模板支持时展示；监控编辑和运行详情展示基准配置。
- 动态阈值、7/30 天均值波动率等算法不在本阶段，等周期差值/比率稳定后再评估。

实现补充：已落地 `t_yak_ops_quality_monitor_compare_dataset` 与规则/执行表新增列，三套初始化 SQL 与 [v2.2-migration.md](./v2.2-migration.md) 已同步；新增 `TABLE_ROW_COUNT_COMPARE_DIFF`、`TABLE_ROW_COUNT_COMPARE_RATIO` 模板和 `DataQualityCompareMode`，监控编辑页支持配置同数据源已发布对比数据集，规则编辑器按模板支持情况展示比较方式与基准天数；Worker 在同一连接执行目标/对比两条聚合 SQL 并计算差值或比率，周期规则由执行准备阶段按 `project_code + rule_id + business_date - baseline_days` 解析最近终态规则执行指标并冻结到快照（`raw_metric_value` 优先，旧数据兼容从 `metric_value` 数值前缀提取）；执行详情展示原始指标、对比指标、基准值/日期、对比 SQL，规则阈值摘要体现周期比较方式。对比模板首期仅实现表行数差值/比率，其余对比模板后续按需扩展。

---

## 10. 暂不排期 / 明确不做

- **问题数据保留**：抓取并存储问题明细行涉及数据量、敏感信息、目标库写权限和问题数据表管理，先不实现；如后续要做，单独设计存储位置、采样上限和脱敏/权限方案。
- **质量报告模板与周期发送**：DataWorks 中属于企业版能力；yak-ops 先做页面内质量大盘和单表报告，不建设邮件/消息定时报告模板。
- **告警接收人级订阅、去噪管理、值班/on-call**：当前复用通知组满足基础告警；更细的订阅和降噪需要用户/联系方式/值班体系配合，暂不排期。
- **AI 生成规则、智能分析**：依赖外部 AI 服务和 Token，明确不在当前开发路线内。
- **自定义模板与 93 个系统模板全量复刻**：模板由真实需求驱动逐个补充；自定义模板需要动态参数表单、SQL 安全与版本管理，暂不排期。
- **动态阈值/智能基线算法**：先用固定周期差值/比率满足基础波动检查，算法型动态阈值后续评估。
- **多字段唯一、表大小、分组指标、字段映射一致性等复杂模板**：按后续用户反馈逐个补充，并先明确数据库方言支持范围。
- **DataWorks 专属概念**：工作空间/模式/环境/Quota/数据地图/血缘跳转等不以 yak-ops 现有项目、数据源、Worker Group、已发布模型强行模拟。

---

## 11. 横向工程约定与验收

### 11.1 数据与快照

- 规则/监控编辑只影响后续执行；历史 execution、rule execution 和处理记录不可被后续编辑覆盖。
- 每次执行冻结目标模型最新成功发布、业务日期、WHERE（含日期变量原文）、规则阈值/参数、策略、责任人；对比数据集与基准指标在 V2.2 同样冻结。
- 数据库变更是一个迭代的交付物：同步更新 `yak-ops_{mysql,postgresql,h2}.sql`，并在 `docs/data-quality` 记录已有环境的增量迁移 SQL；MySQL 新表使用 `DEFAULT CHARSET=utf8mb4` 不指定 collation。

### 11.2 API 与权限

- 新接口沿用 `/projects/{projectCode}/data-quality` 前缀、`Result<T>`、`@RequestParam` 简单参数 + 复杂 DTO、`PageInfo<T>`、`Page` 分页、项目权限校验和审计规范。
- Worker 与 Master 快照不包含数据源凭证；所有自定义 SQL/WHERE 保持单语句只读校验，日期变量替换发生在安全校验之前且值为受控日期字符串。
- 新增查询一律走 DAO/Mapper，服务层不写 SQL；列表筛选尽量在 SQL 层完成，禁止先查全量再内存分页。

### 11.3 每阶段完成定义（DoD）

1. 后端对应模块单元测试/DAO H2 测试通过，至少覆盖新增校验与状态流转；涉及 Worker 的模板需有编译和评估单测。
2. 后端 `mvn -DskipTests compile`、测试编译与对应测试通过；改动 Java 文件通过 Spotless 检查。
3. 前端类型检查、lint、特性文件 `oxfmt --check` 和生产构建通过；涉及前端交互的关键路径手工验证。
4. 文档更新：`v1-redesign.md` 的已实现范围与本方案对应阶段状态、模板/指标口径说明、三套 DDL 与迁移说明。
5. 不引入 MVP 兼容分支、无意义包装或未使用配置项；后续阶段前置未完成时不提前切换到下一阶段。

---

## 12. 建议执行顺序与需确认决策

建议按 **V1.1 → V1.2 → V2.0 → V2.1 → V2.2** 推进：

- V1.1 立即启动即可，风险低且直接解决真实分区表使用和问题跟踪问题。
- V1.2 在 V1.1 验证后做，先统一指标口径再写聚合 SQL 与图表。
- V2.0 采用工作流 `DATA_QUALITY` 任务节点 + Worker 失败退出复用原生调度阻断，不修改调度状态机；已实现，后续根据使用反馈再评估是否需要更细的节点超时或编排能力。
- V2.1、V2.2 根据前序使用反馈决定是否拆分更小迭代，尤其批量向导和对比数据集应避免一次性堆叠。

进入各阶段前需要确认的决策：

| 阶段 | 决策点 | 建议默认 |
| --- | --- | --- |
| V1.1 | 日期变量语法与允许格式 | 采用第 5.1 节语法；仅支持业务日期偏移和四种格式 |
| V1.1 | 手动运行默认业务日期 | UI 默认前一天；API 未传时保持当天 |
| V1.2 | 大盘“最近一次结果”和通过率窗口口径 | 按业务日期窗口、每规则取窗口内最近一次结果；实现前用样例复核 |
| V2.0 | 真实阻塞的实现方式 | 工作流中显式编排 `DATA_QUALITY` 任务节点；Worker 命中阻塞策略以失败退出，由原生调度器阻断下游 |
| V2.0 | 存量监控如何开启真实阻塞 | 新增 `block_enforcement_enabled` 默认关闭，用户显式开启后才在节点执行时生效 |
| V2.0 | 阻塞策略组合范围与触发失败策略 | 保留现有组合配置；`enforceBlocking=true` 时按 `severity:checkResult` 命中判定，准备/执行/投递失败均按任务失败处理 |
| V2.1 | 批量配置范围 | 首期只开放表级模板，字段级模板后置 |
| V2.2 | 对比数据集范围 | 必须为已发布模型且与目标同数据源；跨数据源后置 |
| V2.2 | 基准日期匹配 | 精确匹配向前 `baseline_days` 天的业务日期，缺失即 CHECK_FAILED |