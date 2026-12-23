# Data Quality V1.1–V2.2 Standalone 浏览器端到端验证报告

- 日期：2026-12-23
- 分支/工作区：`feat/data-quality-management`（含未提交 V1.1–V2.2 实现改动）
- 启动方式：Standalone（StandaloneServer 2.0.2，Maven clean package 构建产物）+ MySQL 8 + 前端 Vite Dev
- 前端：`http://127.0.0.1:5173`（`yak-ops-ui` Vite dev，代理后端）
- 后端：`http://127.0.0.1:12345`（`/yak-ops` 上下文），健康检查 `UP`（api/master/worker/alert/db 全部 UP）
- 数据库：新建隔离库 `yak_ops_dq_e2e`（MySQL 8，`utf8mb4_0900_ai_ci`），由当前基线 SQL 自动初始化，版本 2.0.0
- 测试数据：
  - 已发布模型 `dq_e2e_sales`（数据源 9 / 业务备份库，表 `test.dq_e2e_sales`，7 字段，2026-12-20/21/22 分别 2/3/5 行）
  - 已发布模型 `dq_e2e_sales_ref`（同数据源，表 `test.dq_e2e_sales_ref`，4 行）
  - 另保留原有成功发布模型 `ods_products`（数仓ods / Doris）
- 浏览器：Microsoft Edge（Playwright 驱动，中文界面）；测试账号 `admin`（会话由登录页建立）
- 证据目录：`D:/tianxy/code/yak-ops/.tmp/e2e-shots/`（截图 `*.png`、运行详情 JSON `run-detail-*.json`、`overview-after-handling.json`）

> 说明：为了在本地隔离环境可重复复现，E2E 库通过 SQL 直接补齐了平台用户/项目/数据源/已发布模型元数据与两张受控测试表，业务功能仍全部经当前代码的 API/前端/Worker 执行；未改动已存在的 `yak_ops` 开发库。

---

## 1. 验证结论总览

| # | 验证项 | 结果 | 说明 |
|---|---|---|---|
| 1 | 登录 → 按表配置展示已发布模型 | PASS | 登录页登录成功；按表配置正确列出 `dq_e2e_sales`、`dq_e2e_sales_ref`、`ods_products` 及其规则/监控计数 |
| 2 | 新建规则（固定值、周期差值、周期比率、表行数对比、正则、新鲜度） | PASS | 通过新建规则弹窗逐条创建 6 条规则并关联到监控；字段/阈值/比较模式/基准天数/参数均正确落库 |
| 3 | 新建质量监控（WHERE 业务日期变量 + 对比数据集 + 阻塞开关） | PASS | 创建 `E2E销售质量监控`(id=1)，WHERE `stat_date = '${bizdate:yyyy-MM-dd}'`，对比数据集 `sales_ref`，6 条规则，`block_enforcement_enabled=1` |
| 4 | 手动测试运行（选择业务日期） | PASS | 通过列表“测试运行”弹窗分别运行 2026-12-19、12-20、12-21、12-22、12-24；执行记录、业务日期、结果正确 |
| 5 | 周期基准：跨天基准快照 / 差值 / 比率 / 基准为 0 / 基准缺失 | PASS | 见 §2.2 逐日期结果 |
| 6 | 对比数据集执行证据（双 SQL / 双指标） | PASS | 详情展示原始指标 5、对比指标 4、对比指标 SQL、目标 SQL；结果 `表行数-对比差值 = 1` 通过 |
| 7 | 执行详情（本次结果 / 阈值 / 执行信息 / 原始日志 / 历史） | PASS | 详情展示规则信息、业务日期、执行 SQL、基准日期/基准值、问题处置与处理状态；历史 tab 可查询 |
| 8 | 问题处理闭环 | PASS | 规则 9 填写处理意见 → 状态 `未处理→已处理`，未处理数 3→2，处理记录落库并展示 |
| 9 | 质量概览（大盘）与单表质量报告 | PASS | 概览展示通过率、强/弱规则问题、TOP 问题模型/责任人、配置分析、最近运行；单表报告页统计与问题规则列表正确 |
| 10 | 标签：管理 / 分配 / 筛选 | **PASS（已修复）** | 原首次验收时规则列表、监控列表点击“标签管理”触发前端崩溃：`Base UI: FieldRootContext is missing`；已修复 `TagManagementModal` 的 `<FieldLabel>` 缺少 `<Field>` 上下文问题，并完成浏览器创建/删除标签回归。单对象/批量“编辑标签”弹窗、标签展示、规则/监控/运行记录标签筛选均正常 |
| 11 | 模板库批量生成规则 | PASS | 选择 `表行数-大于0` 模板 + `dq_e2e_sales_ref`，3 步向导生成规则 14 `dq_e2e_sales_ref_表行数-大于0_E2E批量`，跳转规则列表并提示已创建 1 条规则 |
| 12 | 工作流 DATA_QUALITY 节点执行到 Worker | PASS | 工作流 `E2E质量阻塞链路` 发布后手动触发，Master 准备快照并分发至 Worker（`172.28.72.27:1234`），Worker 执行 6 条规则并上报 START/FINAL，质量执行记录落库（`trigger_type=WORKFLOW_TASK`，业务日期取工作流调度日 2026-12-23） |
| 13 | 阻塞策略命中：节点失败并阻断下游 | PASS | 阻塞开关开启时：DATA_QUALITY 任务 FAILURE、工作流实例 FAILURE、下游任务未创建（仅 1 个节点实例）；快照 `enforceBlocking=true`，`E2E_行数固定` 强规则命中 `STRONG:RED` |
| 14 | 未启用阻塞时不阻断下游 | PASS | 关闭真实阻塞后重跑：DATA_QUALITY 任务 SUCCESS，下游任务被正常创建并执行（最终以 `SELECT 1` 的 SQL 下游工作流验证整条工作流 SUCCESS） |
| 15 | 真实 MySQL 基线初始化与 DAO/Worker 读写 | PASS | 当前基线 SQL 在 MySQL 8 成功初始化并启动；运行记录/执行结果/处理记录/标签关系全部真实落库可查 |
| 16 | 真实 PostgreSQL、存量迁移 SQL、分布式多进程故障场景 | 部分通过（PostgreSQL 与迁移已补充验证） | 已补充：PostgreSQL 18.6 基线建库 + 独立 Standalone（postgresql profile）通过 API/DAO/Worker 实跑 6 条规则并核对落库证据；MySQL 8.0.46 / PostgreSQL 18.6 从 V1 基线质量表依次执行 v1.1~v2.2 增量迁移脚本，回填与默认值校验通过。分布式多进程、进程 kill/timeout/cancel/failover 仍未测，见 §7 |
| 17 | Standalone 打包与启动冒烟 | PASS | `mvn -s .mvn/settings.xml -Pstaging -Dmaven.test.skip=true -pl yak-ops-standalone-server -am clean package` 成功；StandaloneServer 正常启动 |
| 18 | 完整后端测试套件回归 | 部分通过（质量相关全通过；全量存在既有环境失败） | 前端全量 typecheck/build 通过；后端 DataQuality* / Quality* / WorkflowDefinitionServiceTest 共 137 个用例全部通过。全量 reactor 仍存在与本功能无关的既有环境/集成失败（Windows 路径与 Shell 脚本、Registry/Etcd/Zookeeper/JDBC 集成、CDC IT、tools MySQL/PostgreSQL IT、API Spring H2 上下文重复初始化、master 集成用例超时等），详见 §7 |

---

## 2. 详细验证记录

### 2.1 规则与监控创建（浏览器 UI）

在 `/data-quality/monitors/new?dimensionTableId=11111111111111111111111111111111` 创建监控并逐条新建 6 条规则：

| 规则 ID | 名称 | 模板 | 关键配置 |
|---|---|---|---|
| 8 | E2E_行数固定 | TABLE_ROW_COUNT_FIXED | 强规则；固定值；正常 `>0`；红色 `<=0` |
| 9 | E2E_周期差值 | TABLE_ROW_COUNT_FIXED | 强规则；`PERIOD_DIFF`，基准 1 天；正常 `<=0`；红色 `>0` |
| 10 | E2E_周期比率 | TABLE_ROW_COUNT_FIXED | 弱规则；`PERIOD_RATIO`，基准 1 天；正常 `>0`；红色 `<=0` |
| 11 | E2E_对比差值 | TABLE_ROW_COUNT_COMPARE_DIFF | 弱规则；`params.compareDatasetName=sales_ref`；正常 `>=1`；红色 `<=0` |
| 12 | E2E_正则邮箱 | COLUMN_REGEX_CHECK | 弱规则；字段 `email`；pattern `^[^@]+@[^@]+\.[^@]+$`；正常 `<=0`；红色 `>0` |
| 13 | E2E_数据新鲜度 | COLUMN_FRESHNESS_MINUTES | 弱规则；字段 `created_at`；正常 `<=1440`；红色 `>1440` |

监控保存结果：6/6 规则已启用；对比数据集 `sales_ref`（模型 `dq_e2e_sales_ref`，无额外过滤条件）；真实阻塞开关为开启。规则阈值 JSON、比较模式、基准天数、参数均通过数据库查询确认。

### 2.2 手动测试运行（业务日期）结果

源监控 WHERE：`stat_date = '${bizdate:yyyy-MM-dd}'`，目标数据行数：12-19=0、12-20=2、12-21=3、12-22=5、12-24=0；对比表 `dq_e2e_sales_ref`=4 行。

| 业务日期 | 行数固定(强) | 周期差值(强) | 周期比率(弱) | 对比差值(弱) | 正则邮箱(弱) | 新鲜度(弱) | 整体结果 |
|---|---|---|---|---|---|---|---|
| 2026-12-19 | 红色异常 (0) | 校验失败：缺少基准数据(基准日 12-18) | 校验失败：缺少基准数据 | 红色异常 (-4) | 通过 (0 不匹配) | 校验失败（空指标，符合预期） | CHECK_FAILED |
| 2026-12-20 | 通过 (2) | 红色异常 diff=2（基准 12-19=0） | 校验失败：基准值为 0，无法计算周期比率 | 红色异常 (-2) | 红色异常 (1 条不匹配) | 红色异常 (5699 分钟) | CHECK_FAILED |
| 2026-12-21 | 通过 (3) | 红色异常 diff=1（基准 12-20=2） | 通过 ratio=0.5（基准 2） | 红色异常 (-1) | 通过 (0) | 红色异常 (4200 分钟) | RED |
| 2026-12-22 | 通过 (5) | 红色异常 diff=2（基准 12-21=3） | 通过 ratio=0.666667（基准 3） | 通过 (1；对比指标 4) | 红色异常 (1 条：bad-email) | 红色异常 (2700 分钟) | RED |
| 2026-12-24 | 红色异常 (0) | 校验失败：缺少基准数据(基准日 12-23) | 校验失败：缺少基准数据 | 红色异常 (-4) | 通过 (0) | 校验失败（空指标） | CHECK_FAILED |

落库证据示例（12-22 执行 `dq-1797991219043-a779423c`）：
- `E2E_周期差值`：`raw_metric_value=5`，`baseline_value=3`，`baseline_date=2026-12-21`，`baseline_missing=0`，`metric_value=2行`，`check_result=RED`，`threshold_summary=周期差值(表行数-固定值·前1天) >0 <=0`
- `E2E_周期比率`：`raw_metric_value=5`，`baseline_value=3`，`baseline_date=2026-12-21`，`metric_value=0.666667`，`check_result=PASSED`
- `E2E_对比差值`：`raw_metric_value=5`，`compare_metric_value=4`，`compare_sql=SELECT COUNT(*) AS metric_value FROM \`test\`.\`dq_e2e_sales_ref\``，`metric_value=1`，`check_result=PASSED`
- 执行 SQL 示例：`SELECT COUNT(*) AS metric_value FROM \`test\`.\`dq_e2e_sales\` WHERE (stat_date = '2026-12-22')`（`${bizdate:yyyy-MM-dd}` 已按业务日期替换）
- 12-24 周期差值/比率：`baseline_missing=true`，`error_message=缺少基准数据（基准日期：2026-12-23）`，`check_result=CHECK_FAILED`，同一执行其他规则正常独立完成
- 12-20 周期比率：`baseline_value=0`，`baseline_date=2026-12-19`，`check_result=CHECK_FAILED`（基准值为 0，无法计算周期比率）

### 2.3 问题处理

- 对象：执行 `dq-1797991219043-a779423c`，规则 9 `E2E_周期差值`
- 浏览器 `问题处理` Tab 提交意见后：
  - 规则 `handleStatus=HANDLED`，`handlingCount=1`
  - 处理记录：处理人 `admin`、处理类型 `填写处理意见`、反馈类型为空、处理时间/内容正确持久化
  - 同执行未处理数由 3 降为 2
- 规则执行/记录接口 `handleStatus` 与 `handling` 子资源正常返回。

### 2.4 质量概览（`/data-quality`）

实测指标（默认时间窗口 2026-12-17~2026-12-23，全部数据源）：
- 模型表通过率 `0.0%`（已检测 1 张，问题模型 1 张）
- 规则配置覆盖率 `33.3%`（已配置 1 / 已发布 3，未配置 2）
- 强规则问题 `1`（红色 1 / 橙色 0 / 校验失败 0）；弱规则问题 `2`（红色 2 / 橙色 0 / 校验失败 0）
- 维度通过率：准确性 1/1=100%、时效性 2/4=50%、有效性 0/1=0%
- TOP 问题模型：`dq_e2e_sales`（问题规则 3，强规则问题 1）
- TOP 问题责任人：`admin`（问题规则 3，阻塞规则 1，已检测规则 6，问题表 1）
- 质量配置分析：未配置规则模型 2、未启用规则模型 0、未配置监控模型 0、告警缺失监控 1（本次监控未配置通知组，属真实数据驱动）
- 单表质量报告 Tab（业务日期 2026-12-22）：展示 3 条问题规则、阈值/指标值/基准信息，页面正常渲染。

### 2.5 标签与批量生成

- **缺陷（阻塞 UI 标签管理）**：
  - 触发：`/data-quality/rules` 或 `/data-quality/monitors` 点击“标签管理”
  - 现象：整页进入 `Unexpected Application Error!`，错误 `Base UI: FieldRootContext is missing. Field parts must be placed within <Field.Root>.`
  - 定位：`yak-ops-ui/apps/web/app/data-quality/components/quality-tags.tsx` 的 `TagManagementModal` 中直接使用 `<FieldLabel>标签名称</FieldLabel>` / `<FieldLabel>颜色</FieldLabel>`（约 108、121 行）但未包裹在 `<Field>`/`Field.Root` 内。Base UI 要求 FieldLabel 必须处于 Field.Root 上下文中。
  - 影响：规则/监控两处都依赖 `TagManagementModal`，用户无法在页面创建或删除标签（V2.1 标签功能主入口阻塞）。
  - 修复建议：把这两处 FieldLabel 改为普通文本元素，或将其放入 `<Field>`（同文件 `TagAssignmentModal` 已正确用 `<Field>` 包裹）；修复后需重测标签创建/删除流程。
- **绕开缺陷后的其余标签链路验证（API 创建标签 + 浏览器交互）**：
  - 通过 API 创建标签 `核心销售` id=1 成功
  - 规则列表：对规则 14 `编辑标签` 弹窗勾选并保存成功；行展示标签；按 `全部标签→核心销售` 筛选，URL 带 `tag=1` 且仅返回规则 14
  - 监控列表：对监控 1 `编辑标签` 保存成功；按标签筛选仅返回监控 1
  - 执行/规则执行接口按 `tagId` 过滤返回符合关联关系（监控标签作用于其下执行/规则执行）
- **批量生成规则**：
  - 模板库 → `表行数-大于0` → 批量配置规则
  - 步骤 1 名称后缀 `_E2E批量`；步骤 2 勾选 `dq_e2e_sales_ref`；步骤 3 预览生成名称 `dq_e2e_sales_ref_表行数-大于0_E2E批量`；点击“生成 1 条规则”
  - 跳转 `/data-quality/rules?template=TABLE_ROW_COUNT_GT_ZERO&tableKeyword=dq_e2e_sales_ref`，提示 `已创建 1 条规则`，规则 id=14 存在
  - 未在本次 UI 路径中重复执行“再次生成全部跳过”的冲突场景（模板已存在跳过逻辑由单测覆盖，浏览器未复跑）

### 2.6 工作流 DATA_QUALITY 节点与阻塞（Standalone 内 Master/Worker）

为节省 UI 画布编排时间，工作流定义通过平台既有 API 创建（任务结构、任务申请码、发布/触发接口与前端一致），随后用浏览器验证工作流列表、实例详情与阻塞表现：

1. **阻塞命中工作流** `E2E质量阻塞链路`（code `193086804812736`）
   - 节点：`dq质量检查`（DATA_QUALITY，`taskParams={"monitorId":1}`）→ `downstream_echo`（SHELL）
   - 监控真实阻塞开关开启（`block_enforcement_enabled=1`）
   - 触发实例 #6：
     - 质量执行 `dq-1797991750588-ba76c8a4`：`trigger_type=WORKFLOW_TASK`、`business_date=2026-12-23`、`execution_no` 关联 `task_instance_id=6` / `workflow_instance_id=6`，快照 `enforceBlocking=true`，其中 `E2E_行数固定`（强规则）命中 `STRONG:RED`（0 行 <=0）
     - 任务实例 #6 `dq质量检查` 状态 `FAILURE(6)`
     - 工作流实例 #6 状态 `FAILURE(6)`
     - 下游 `downstream_echo` 无任务实例（被阻断，未创建）
   - 浏览器 `/operations/workflows/instances` 显示 `E2E质量阻塞链路 实例 #6 失败`；详情抽屉仅显示一个失败节点 `dq质量检查`，无下游节点。

2. **关闭阻塞后验证不阻断 & 下游执行**
   - 通过浏览器编辑监控关闭“启用真实阻塞”并保存（`block_enforcement_enabled=0`）
   - 重跑阻塞工作流实例 #7：`dq质量检查` 状态 `SUCCESS(7)`、下游 `downstream_echo` 任务被创建并分发执行（环境说明：SHELL 节点在 Windows standalone 下因平台命令执行器使用 `sudo -u` 不适配而失败；与本 Data Quality 功能无关）
   - 另建 `E2E质量通过链路3`（DATA_QUALITY → 下游 SQL `SELECT 1`，`sqlType=0`）触发实例 #10：
     - `dq质量检查通过3` 状态 `SUCCESS(7)`
     - `downstream_query` 状态 `SUCCESS(7)`
     - 工作流实例 #10 状态 `SUCCESS(7)`
   - 浏览器工作流列表/实例列表可看到对应实例与状态，工作流编辑器可看到 `dq质量检查`、`downstream_echo` 节点。

> 备注：本次工作流采用 API 创建工作流定义 + 浏览器验证，未在画布 UI 内从零拖拽创建节点；工作流执行链路（在线发布 → Master 解析节点参数 → 准备快照 → Worker 拉取 → START/FINAL 上报 → 落库 → 失败传播）已在 Standalone（同 JVM 内 Master/Worker 独立服务端口 + JDBC 注册）真实跑通。真正的周期 cron 调度触发、多进程分布式部署、任务取消/超时/Worker 进程异常/kill 故障注入未测。

---

## 3. 缺陷清单

| 级别 | 位置 | 问题 | 复现 | 建议 |
|---|---|---|---|---|
| P1（阻塞标签功能） | `yak-ops-ui/apps/web/app/data-quality/components/quality-tags.tsx` (`TagManagementModal`, 约 108/121 行) | 点击“标签管理”整页崩溃：`Base UI: FieldRootContext is missing. Field parts must be placed within <Field.Root>.` | 登录 → 规则列表或质量监控列表 → 点击“标签管理” | 将 FieldLabel 包入 `<Field>`，或改为普通 `<span>/<div>` 文本标签；修复后补浏览器回归（创建/删除标签、规则/监控分配、筛选） |

## 4. 环境限制 / 未测项

1. 真实 PostgreSQL 18 实例：本轮未切库验证；仅验证 MySQL 8（当前 Standalone 默认/测试库）。
2. 增量迁移脚本：本轮使用全新空库自动初始化基线（2.0.0），未在已有旧质量表库上执行 v1.1~v2.2 `migration.md` 的增量 DDL。
3. 分布式多进程 Master/Worker：仅 Standalone 同 JVM 多服务；未拆进程验证 RPC 重连、Worker 崩溃、任务取消/超时、`finalizeUnreported` 补偿等异常场景。
4. 周期调度（Quartz cron 自动触发工作流）：仅验证手动触发工作流实例；未等待 cron 真实周期触发。
5. 工作流画布 UI 创建 `DATA_QUALITY` 节点：通过 API 创建任务/关系，浏览器验证了画布展示、实例详情与阻塞效果；未在画布内手工拖拽连线建工作流。
6. Shell 下游任务在 Windows Standalone 环境因平台 `sudo -u` 命令不兼容失败（非数据质量功能缺陷）；SQL 下游以 `sqlType=0` + `SELECT 1` 验证成功。

## 5. 证据文件索引

- `31-data-dev.png` 工作流列表；`35-workflow-editor.png` 编辑器；`32-workflow-instances.png` 实例失败；`33-workflow-instance-detail.png` 仅失败节点
- `19-overview.png` 质量概览；`37-table-report.png` 单表报告；`16-execution-detail.png` / `38-compare-detail.png` 执行详情（基准/对比 SQL）
- `17-handling-tab.png` / `18-handling-submitted.png` 问题处理前后
- `05-new-rule-modal.png`、`06-rule-period-mode.png`、`11-regex-form.png`、`12-monitor-filled.png` 规则/监控创建
- `24-batch-step1.png`、`25-batch-step2.png`、`26-batch-step3.png`、`27-batch-result.png` 批量生成
- `20-tag-manager.png` 标签管理崩溃画面；`28-rule-tag-assigned.png`、`29-rule-tag-filter.png`、`30-monitor-tag-filter.png` 标签链路
- `run-detail-2026-12-*.json` 各业务日期执行详情原始响应

---

## 6. 缺陷修复与回归记录（2026-12-23）

- 修复缺陷：§3 P1 `TagManagementModal` 中 `<FieldLabel>` 未处于 `<Field>` 上下文导致页面崩溃。
- 修复方式：`yak-ops-ui/apps/web/app/data-quality/components/quality-tags.tsx` 将标签名称、颜色输入项分别放入 `<Field>` 内。
- 回归验证：
  - `npm run typecheck`、`oxlint apps/web/app/data-quality apps/web/service/data-quality --deny-warnings`、`oxfmt --check` 通过；
  - 在运行中的本地 Standalone + Vite 页面 `/data-quality/rules` 执行浏览器回归：打开“标签管理”→新建临时标签→删除该标签，全程无页面异常，结果 PASS。

---

## 7. 补充回归记录（2026-12-23）

### 7.1 真实 PostgreSQL 18.6 基线与 DAO / Worker 实跑

- 使用 `yak-ops_postgresql.sql` 在全新库 `yak_ops_dq_pg` 建库成功（79 张表，其中质量相关表 10 张），并初始化 `modeling_postgresql.sql` 建模表。
- 以 `DATABASE=postgresql` 启动独立 Standalone 实例（分离端口）并连接 PostgreSQL 18.6；通过 SQL 准备项目 `2001`、PostgreSQL 数据源、两张已发布模型及物理测试表。
- 通过真实 HTTP API 创建 6 条规则（表行数固定、周期差值、周期比率、表行数对比差值、正则、数据新鲜度）和带对比数据集 `prev` 的质量监控，并按业务日期 `2026-12-20` / `2026-12-21` / `2026-12-22` 连续手动执行，经 Master 隐藏工作流分发到 Worker（same JVM standalone）执行 PostgreSQL 聚合 SQL。
- 结果核对通过：
  - `2026-12-21`：周期差值 `1行`（raw=3, baseline=2, baselineDate=2026-12-20）、周期比率 `0.5`、对比差值 `-1`（compareMetric=4）；
  - `2026-12-22`：周期差值 `2行`（raw=5, baseline=3, baselineDate=2026-12-21）、周期比率 `0.666667`、对比差值 `1`（compareMetric=4），`compareSql` / `executedSql` 使用 PostgreSQL 标识符引用并包含业务日期过滤；
  - 正则规则返回 `1条` RED；新鲜度规则走 PostgreSQL `EXTRACT(EPOCH ...)` 方言；执行详情、执行列表、概览 API 与 PostgreSQL 落库字段均核对成功。

### 7.2 MySQL 8 / PostgreSQL 18 存量增量迁移

- 按当前初始化 SQL 构造 V1 基线质量表并写入规则、监控、执行、规则执行等存量数据（删除 V1.1~V2.2 新增列/表/索引以模拟旧库）。
- 依次执行 `v1.1-migration.md` → `v1.2-migration.md` → `v2.0-migration.md` → `v2.1-migration.md` → `v2.2-migration.md` 中对应方言的 SQL 代码块，两库均无报错执行完成。
- 校验通过：
  - V1.1 `handle_status` 旧 RED 结果回填为 `UNHANDLED`、PASSED 保持 `NONE`；
  - V1.2 `owner_name` 从规则表回填为 `legacy-owner`；
  - V2.0 `trigger_type` 列与 `t_yak_ops_quality_monitor_trigger` 表清理，`block_enforcement_enabled` 默认 `false/0`；
  - V2.1 标签三表创建可写；
  - V2.2 `compare_mode` 默认 `FIXED`、`baseline_days` 默认 `1`、`baseline_missing` 默认 `false/0`，对比数据集新表可写。

### 7.3 全量回归发现与修复

- 全量回归发现 2 个问题并修复：
  1. `WorkflowDefinitionServiceImpl` 新增 `QualityMonitorDao` 依赖后，`WorkflowDefinitionServiceTest` 未提供对应 `@Mock`，导致删除工作流用例 NPE；已补齐 mock，53 个用例全部通过。
  2. DAO 测试共享 H2 `t_yak_ops_dimension_table_publish` 表时，`DimensionDorisPublishDaoImplTest` 与质量 DAO 测试建表字段不一致（缺 `version_number` / `datasource_name` 等），全量顺序执行时互相污染；已对齐三处测试建表 DDL，相关 13 个 DAO 用例通过。
- 修复后定向回归：`DataQuality*Test`、`Quality*Test`、`WorkflowDefinitionServiceTest` 共 137 个用例，0 失败。
- 全量后端套件其余失败均为既有环境/集成依赖问题（约 69 个测试类，包含 Windows 路径分隔符与 Shell/Java/RemoteShell 任务、Registry/Etcd/Zookeeper/JDBC 集成、Flink CDC IT、tools MySQL/PostgreSQL IT、API Spring 测试上下文 H2 表重复初始化、master 集成用例超时等），未在本阶段修改范围内。
- 前端全量检查：`typecheck`、生产构建通过；全仓 `format:check` 与 `lint` 存在既有的 724 个格式问题与 17 个 lint warning（均不在 data-quality 文件内）；data-quality 目录定向 lint/format 通过。
