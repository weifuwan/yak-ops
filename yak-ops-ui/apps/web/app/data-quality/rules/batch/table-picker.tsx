import { Button, Input, Modal, Table, type TableColumns } from "@yak-ops/yak-ui";
import { useState } from "react";
import type { DataQualityTable } from "@/service/data-quality";
import { QualitySelect } from "../../components/quality-list-search";

export function tableName(table: DataQualityTable) {
  return table.dimensionTableName || table.targetTable || table.dimensionTableId;
}

export function TablePicker({
  tables,
  existing,
  configured,
  onAdd,
  onClose,
}: {
  tables: DataQualityTable[];
  existing: Set<string>;
  configured: Set<string>;
  onAdd: (tables: DataQualityTable[]) => void;
  onClose: () => void;
}) {
  const [keyword, setKeyword] = useState("");
  const [source, setSource] = useState("ALL");
  const [filter, setFilter] = useState("ALL");
  const [ids, setIds] = useState<string[]>([]);
  const options = new Map<string, string>();
  const term = keyword.trim().toLowerCase();
  const filtered = tables.filter((t) => {
    options.set(String(t.datasourceId), t.datasourceName || `数据源 #${t.datasourceId}`);
    return (
      (source === "ALL" || String(t.datasourceId) === source) &&
      (filter !== "unused" || !configured.has(t.dimensionTableId)) &&
      (filter !== "disabled" || !t.enabledRuleCount) &&
      [t.dimensionTableName, t.tableCnName, t.targetTable, t.databaseName, t.dimensionTableId]
        .join(" ")
        .toLowerCase()
        .includes(term)
    );
  });
  const limit = 200 - existing.size;
  const columns: TableColumns<DataQualityTable> = [
    {
      key: "table",
      title: "表名 / 描述",
      minWidth: 220,
      render: (_, t) => (
        <div>
          <div className="font-medium">{tableName(t)}</div>
          <div className="text-[var(--yak-components-muted-text)]">{t.tableCnName || t.remark}</div>
        </div>
      ),
    },
    {
      key: "source",
      title: "Doris 数据源 / 数据库",
      minWidth: 170,
      render: (_, t) => [t.datasourceName, t.databaseName].filter(Boolean).join(" / "),
    },
    { key: "owner", title: "表负责人", dataIndex: "tableOwner", width: 110 },
    {
      key: "used",
      title: "此模板已配置",
      width: 106,
      render: (_, t) => (configured.has(t.dimensionTableId) ? "是" : "否"),
    },
    { key: "monitor", title: "监控数", width: 80, render: (_, t) => t.monitorCount ?? 0 },
  ];
  return (
    <Modal
      open
      title="添加已发布的 Doris 表"
      onClose={onClose}
      width={940}
      footer={
        <>
          <span className="mr-auto text-xs" role="status">
            已选 {ids.length} 张，可添加 {limit} 张{ids.length > limit ? "，请减少选择数量" : ""}
          </span>
          <Button size="sm" variant="secondary" onClick={onClose}>
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isDisabled={!ids.length || ids.length > limit}
            onClick={() => onAdd(tables.filter((t) => ids.includes(t.dimensionTableId)))}
          >
            添加
          </Button>
        </>
      }
    >
      <div className="mb-3 flex flex-wrap gap-2">
        <div className="w-60">
          <Input
            size="small"
            variant="outlined"
            type="search"
            aria-label="搜索模型或表名"
            placeholder="搜索模型、中文名或表名"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
          />
        </div>
        <QualitySelect
          className="w-52"
          value={source}
          label="Doris 数据源"
          options={[["ALL", "全部 Doris 数据源"], ...options]}
          onChange={setSource}
        />
        <QualitySelect
          value={filter}
          label="配置状态"
          options={[
            ["ALL", "全部模型"],
            ["unused", "未配置此模板"],
            ["disabled", "未启用规则"],
          ]}
          onChange={setFilter}
        />
        <Button size="sm" variant="ghost" isDisabled={!ids.length} onClick={() => setIds([])}>
          清空已选
        </Button>
      </div>
      <Table
        columns={columns}
        dataSource={filtered}
        rowKey="dimensionTableId"
        size="small"
        pagination={false}
        scroll={{ y: "48vh" }}
        emptyText={
          tables.length ? "没有匹配的模型表" : "暂无已发布的 Doris 表，请先在数据建模中发布模型。"
        }
        rowSelection={{
          selectedRowKeys: ids,
          onChange: (keys) => setIds(keys.map(String)),
          getCheckboxProps: (table) => ({ disabled: existing.has(table.dimensionTableId) }),
        }}
      />
    </Modal>
  );
}
