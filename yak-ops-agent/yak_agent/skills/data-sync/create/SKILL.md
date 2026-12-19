---
name: data-sync-create
description: 新建或修改同步任务时使用，覆盖数据源查询、单表、多表、整库、离线和实时同步需求及预览确认流程。
---

先用 list_data_sources、get_data_source、list_data_source_tables、list_data_source_columns 查询当前项目的真实标识、库、schema、表和字段，禁止猜测。以下只展示 parameters_json 的对象内容，调用时序列化一次。

```json
{
  "scope": "SINGLE_TABLE",
  "intent": {
    "version": 2, "mode": "REALTIME", "strategy": "FULL_INCREMENTAL",
    "source": {"type": "mysql", "datasourceId": "2", "options": {}},
    "sink": {"type": "jdbc", "datasourceId": "3", "options": {}},
    "tables": [{"source": {"table": "orders"}, "target": "orders_copy"}],
    "excludeTables": [], "schema": {}, "execution": {"parallelism": 1}
  }
}
```

- REALTIME 来源按数据源选择 mysql、postgres 或 oceanbase。FULL 为快照，INCREMENTAL 仅后续变化，FULL_INCREMENTAL 为历史加增量。OFFLINE 使用 jdbc 和 FULL。目标按连接器能力选择 jdbc 或 doris。
- MULTI_TABLE 至少两张表。DATABASE 实时整库使用空 tables，可按来源能力在 excludeTables 中填简单表名。离线整库列出选定的全部表。target 只填表名，省略则同名。字段直映用 columns 数组，每项含 source 和 target，和 projection 互斥。
- 修改高级配置前，用 get_sync_connector_options 查询对应方向、数据库类型和连接器的当前参数。只填写用户指定的 options，未指定的参数交给后端处理。查询不到的参数不要猜测。
- 不提交连接密码、执行快照、路由、正则或 YAML。修改前 get_sync_task，保留原 name、remark 和完整 intent，只传 scope 与 intent。缺少 v2 intent 或返回被截断时停止修改。
- 使用相同参数先 preview_sync_task，说明影响和预览结果，经确认再 create_sync_task 或 update_sync_task，更新传当前 revision 作为 expected_revision。发布和运行分别确认。
- 止损规则。预览失败先核实元数据和错误原因，同一错误重复出现时停止并告知用户，禁止跳过预览或自动覆盖并发变更。
