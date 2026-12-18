import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Button, Input, Modal, Table, type TableColumns } from "@yak-ops/yak-ui";

import { listAllDataSourceTables } from "@/service/datasource";
import {
  catalogPath,
  tableKey,
  tablePathLabel,
  type DataSyncTablePath,
} from "../../connectors/catalog/table-catalog";

interface Props {
  dataSourceId: string;
  database: string;
  schema?: string;
  excludedPaths: string[];
  onCancel: () => void;
  onConfirm: (paths: string[]) => void;
}

function pathKey(value: string): string {
  const parts = value.split(".");
  return tableKey({
    database: parts[0] || "",
    schema: parts.length === 3 ? parts[1] : undefined,
    table: parts[parts.length - 1] || "",
  });
}

export function DatabaseExcludeTablesDialog({
  dataSourceId,
  database,
  schema,
  excludedPaths,
  onCancel,
  onConfirm,
}: Props) {
  const [keyword, setKeyword] = useState("");
  const [pageNo, setPageNo] = useState(1);
  const [pageSize, setPageSize] = useState(100);
  const [checked, setChecked] = useState(() => excludedPaths.map(pathKey));

  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const query = useQuery({
    queryKey: [
      "data-sync-database-exclude-catalog",
      currentUser?.id,
      currentWorkspace?.id,
      dataSourceId,
      database,
      schema,
    ],
    queryFn: ({ signal }) => listAllDataSourceTables(dataSourceId, database, signal, 200, schema),
  });

  const tables = useMemo(() => (query.data ?? []).map(catalogPath), [query.data]);
  const filteredTables = useMemo(() => {
    const normalized = keyword.trim().toLocaleLowerCase();
    if (!normalized) return tables;
    return tables.filter((table) => tablePathLabel(table).toLocaleLowerCase().includes(normalized));
  }, [tables, keyword]);
  const pageTables = filteredTables.slice((pageNo - 1) * pageSize, pageNo * pageSize);
  const allTablesExcluded =
    tables.length > 0 && tables.every((table) => checked.includes(tableKey(table)));

  const columns: TableColumns<DataSyncTablePath> = [
    {
      key: "table",
      title: "表名称",
      render: (_, row) => (
        <span className="block truncate" title={tablePathLabel(row)}>
          {tablePathLabel(row)}
        </span>
      ),
    },
  ];

  const confirm = () => {
    const selectedPaths = tables
      .filter((table) => checked.includes(tableKey(table)))
      .map(tablePathLabel);
    const knownPaths = new Set(tables.map(tablePathLabel));
    const missingPaths = excludedPaths.filter((path) => !knownPaths.has(path));
    onConfirm([...selectedPaths, ...missingPaths]);
  };

  return (
    <Modal
      open
      centered
      width={760}
      title="选择排除表"
      onClose={onCancel}
      footer={
        <>
          <Button variant="secondary" size="sm" onClick={onCancel}>
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isDisabled={query.isFetching || query.isError || allTablesExcluded}
            onClick={confirm}
          >
            确认
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        <Input
          size="small"
          variant="outlined"
          value={keyword}
          placeholder="搜索表名"
          maxLength={256}
          onChange={(event) => {
            setKeyword(event.target.value);
            setPageNo(1);
          }}
        />
        {query.isError ? (
          <Alert>
            <div className="flex items-center justify-between gap-3">
              <span>
                {query.error instanceof Error ? query.error.message : "获取数据库表清单失败"}
              </span>
              <Button size="sm" variant="secondary" onClick={() => void query.refetch()}>
                重试
              </Button>
            </div>
          </Alert>
        ) : null}
        {allTablesExcluded ? <Alert>至少保留一张需要同步的数据表。</Alert> : null}
        <Table<DataSyncTablePath>
          columns={columns}
          dataSource={pageTables}
          rowKey={tableKey}
          size="small"
          rowSelection={{
            selectedRowKeys: checked,
            onChange: (keys) => setChecked(keys.map(String)),
          }}
          pagination={
            filteredTables.length
              ? {
                  current: pageNo,
                  pageSize,
                  total: filteredTables.length,
                  pageSizeOptions: [50, 100, 200],
                  pageSizeLabel: "每页显示：",
                  showSizeChanger: true,
                  disabled: query.isFetching,
                  onChange: (nextPage, nextPageSize) => {
                    setPageNo(nextPage);
                    setPageSize(nextPageSize);
                  },
                }
              : false
          }
          loading={query.isFetching}
          scroll={{ y: 360 }}
          emptyText="没有匹配的数据表"
        />
        <div className="flex items-center justify-between text-xs text-[var(--yak-components-muted-text)]">
          <span>已选择 {checked.length} 张排除表</span>
          <span>共 {tables.length} 张表</span>
        </div>
      </div>
    </Modal>
  );
}
