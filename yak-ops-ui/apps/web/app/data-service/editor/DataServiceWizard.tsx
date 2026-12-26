import { useQuery } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Combobox,
  ComboboxContent,
  ComboboxInput,
  ComboboxItem,
  ComboboxItemIndicator,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  toast,
} from "@yak-ops/yak-ui";
import { useEffect, useMemo, useState } from "react";

import {
  listAllDataSourceCatalogTables,
  listDataSourceCatalogColumns,
  listDataSourceColumns,
  listDataSourceDatabases,
  listDataSourceSchemas,
  listDataSourceTables,
} from "@/service/datasource";

type ConditionOperator = "=" | "<>" | ">" | ">=" | "<" | "<=" | "LIKE";

interface ConditionRow {
  id: number;
  column: string;
  operator: ConditionOperator;
  paramName: string;
}

const OPERATOR_ITEMS: Record<ConditionOperator, string> = {
  "=": "= 等于",
  "<>": "≠ 不等于",
  ">": "> 大于",
  ">=": "≥ 大于等于",
  "<": "< 小于",
  "<=": "≤ 小于等于",
  LIKE: "LIKE 模糊匹配",
};

const DATABASE_QUALIFIED_TYPES = new Set([
  "MYSQL",
  "DORIS",
  "STARROCKS",
  "CLICKHOUSE",
  "OCEANBASE",
]);

const SYSTEM_DATABASES = new Set([
  "information_schema",
  "mysql",
  "performance_schema",
  "sys",
  "pg_catalog",
  "pg_toast",
  "template0",
  "template1",
]);

function safeParamName(column: string, existing: ConditionRow[]): string {
  let base = column.replace(/[^A-Za-z0-9_]/g, "_");
  if (!base) base = "param";
  if (/^\d/.test(base)) base = `p_${base}`;
  const used = new Set(existing.map((row) => row.paramName));
  let candidate = base;
  let suffix = 2;
  while (used.has(candidate)) {
    candidate = `${base}_${suffix}`;
    suffix += 1;
  }
  return candidate;
}

function conditionSql(row: ConditionRow): string {
  const param = row.paramName.trim();
  if (row.operator === "LIKE") {
    return `${row.column} LIKE CONCAT('%', :${param}, '%')`;
  }
  return `${row.column} ${row.operator} :${param}`;
}

export function DataServiceWizard({
  dataSourceId,
  dbType,
  scope,
  onApply,
}: {
  dataSourceId: string;
  dbType?: string;
  scope: string;
  onApply: (sql: string) => void;
}) {
  const [database, setDatabase] = useState("");
  const [schema, setSchema] = useState("");
  const [tableName, setTableName] = useState("");
  const [selectedColumns, setSelectedColumns] = useState<string[]>([]);
  const [conditions, setConditions] = useState<ConditionRow[]>([]);
  const [conditionSeq, setConditionSeq] = useState(1);
  const [sortColumn, setSortColumn] = useState("");
  const [sortDirection, setSortDirection] = useState<"ASC" | "DESC">("ASC");

  const validId = Boolean(dataSourceId);

  useEffect(() => {
    setDatabase("");
    setSchema("");
    setTableName("");
    setSelectedColumns([]);
    setConditions([]);
    setSortColumn("");
  }, [dataSourceId]);

  useEffect(() => {
    setSchema("");
    setTableName("");
    setSelectedColumns([]);
    setConditions([]);
    setSortColumn("");
  }, [database]);

  useEffect(() => {
    setTableName("");
    setSelectedColumns([]);
    setConditions([]);
    setSortColumn("");
  }, [schema]);

  const databasesQuery = useQuery({
    queryKey: ["data-service", scope, "wizard", "databases", dataSourceId],
    queryFn: () => listDataSourceDatabases(dataSourceId),
    enabled: validId,
  });
  const databases = useMemo(
    () => (databasesQuery.data ?? []).filter((name) => !SYSTEM_DATABASES.has(name.toLowerCase())),
    [databasesQuery.data],
  );

  const schemasQuery = useQuery({
    queryKey: ["data-service", scope, "wizard", "schemas", dataSourceId, database],
    queryFn: ({ signal }) => listDataSourceSchemas(dataSourceId, database, signal),
    enabled: validId && Boolean(database),
  });
  const schemas = schemasQuery.data ?? [];
  const schemaMode = schemas.length > 0;

  useEffect(() => {
    if (schemaMode && !schema && schemas.length > 0) {
      setSchema(schemas[0]);
    }
  }, [schemaMode, schema, schemas]);

  const tablesQuery = useQuery({
    queryKey: [
      "data-service",
      scope,
      "wizard",
      "tables",
      dataSourceId,
      database,
      schema,
      schemaMode,
    ],
    queryFn: ({ signal }) =>
      schemaMode
        ? listAllDataSourceCatalogTables(dataSourceId, database, signal, 200, schema)
        : listDataSourceTables(dataSourceId, { database, limit: 200 }, signal),
    enabled: validId && Boolean(database) && (!schemaMode || Boolean(schema)),
  });
  const tables = useMemo(() => tablesQuery.data ?? [], [tablesQuery.data]);
  const selectedTable = tables.find((table) => table.name === tableName);

  const columnsQuery = useQuery({
    queryKey: [
      "data-service",
      scope,
      "wizard",
      "columns",
      dataSourceId,
      database,
      schema,
      tableName,
      schemaMode,
    ],
    queryFn: ({ signal }) => {
      if (schemaMode) {
        const objectType =
          selectedTable?.type === "VIEW"
            ? "VIEW"
            : selectedTable?.type === "MATERIALIZED_VIEW"
              ? "MATERIALIZED_VIEW"
              : "TABLE";
        return listDataSourceCatalogColumns(
          dataSourceId,
          {
            database,
            schema,
            objectName: tableName,
            objectType,
          },
          signal,
        );
      }
      return listDataSourceColumns(dataSourceId, { database, table: tableName }, signal);
    },
    enabled: validId && Boolean(database) && Boolean(tableName) && (!schemaMode || Boolean(schema)),
  });
  const columns = columnsQuery.data ?? [];

  useEffect(() => {
    setSelectedColumns(columns.map((column) => column.name));
  }, [columnsQuery.data]);

  const tableOptions = useMemo(() => tables.map((table) => table.name), [tables]);
  const columnItems = useMemo(
    () => Object.fromEntries(columns.map((column) => [column.name, column.name])),
    [columns],
  );
  const sortItems = useMemo(
    () => ({
      __NONE__: "不排序",
      ...Object.fromEntries(columns.map((column) => [column.name, column.name])),
    }),
    [columns],
  );

  const chooseTable = (value: string) => {
    setTableName(value);
    setSelectedColumns([]);
    setConditions([]);
    setSortColumn("");
  };

  const toggleColumn = (name: string, checked: boolean) => {
    setSelectedColumns((current) => {
      if (checked) {
        return columns
          .map((column) => column.name)
          .filter((column) => column === name || current.includes(column));
      }
      return current.filter((column) => column !== name);
    });
  };

  const addCondition = () => {
    const defaultColumn =
      columns.find((column) => !conditions.some((row) => row.column === column.name))?.name ??
      columns[0]?.name ??
      "";
    const row: ConditionRow = {
      id: conditionSeq,
      column: defaultColumn,
      operator: "=",
      paramName: safeParamName(defaultColumn, conditions),
    };
    setConditionSeq((current) => current + 1);
    setConditions((current) => [...current, row]);
  };

  const updateCondition = (id: number, patch: Partial<ConditionRow>) => {
    setConditions((current) => current.map((row) => (row.id === id ? { ...row, ...patch } : row)));
  };

  const error = useMemo(() => {
    if (conditions.some((row) => !row.column || !row.paramName.trim())) {
      return "请为每条过滤条件选择字段并填写参数名";
    }
    return undefined;
  }, [conditions]);

  const generatedSql = useMemo(() => {
    if (!tableName) return "";
    const qualifier =
      schema || (dbType && DATABASE_QUALIFIED_TYPES.has(dbType.toUpperCase()) ? database : "");
    const tableRef = qualifier ? `${qualifier}.${tableName}` : tableName;
    const selected = columns.filter((column) => selectedColumns.includes(column.name));
    const selectList = selected.length > 0 ? selected.map((column) => column.name).join(", ") : "*";
    const where = conditions
      .filter((row) => row.column && row.paramName.trim())
      .map((row) => conditionSql(row))
      .join(" AND ");
    const order = sortColumn ? ` ORDER BY ${sortColumn} ${sortDirection}` : "";
    return `SELECT ${selectList} FROM ${tableRef}${where ? ` WHERE ${where}` : ""}${order}`;
  }, [
    columns,
    conditions,
    database,
    dbType,
    schema,
    selectedColumns,
    sortColumn,
    sortDirection,
    tableName,
  ]);

  const apply = () => {
    if (!generatedSql) {
      toast.error("请先选择数据表");
      return;
    }
    if (error) {
      toast.error(error);
      return;
    }
    onApply(generatedSql);
    toast.success("已生成 SQL 并填入编辑器");
  };

  return (
    <div className="flex flex-col gap-4">
      {!validId ? (
        <Alert>
          <span>请先选择数据源</span>
        </Alert>
      ) : null}
      {databasesQuery.isError ? (
        <Alert>
          <span>
            数据库列表加载失败：{(databasesQuery.error as Error)?.message || "请检查数据源连通性"}
          </span>
        </Alert>
      ) : null}
      <div
        className={
          schemaMode
            ? "grid grid-cols-1 gap-3 md:grid-cols-3"
            : "grid grid-cols-1 gap-3 md:grid-cols-2"
        }
      >
        <label className="flex flex-col gap-1.5 text-sm">
          <span>数据库</span>
          <Combobox<string>
            size="small"
            items={databases}
            value={database}
            onValueChange={(value) => setDatabase(String(value ?? ""))}
          >
            <ComboboxInput
              variant="outlined"
              aria-label="数据库"
              placeholder={databasesQuery.isFetching ? "加载中..." : "搜索并选择数据库"}
            />
            <ComboboxContent
              emptyText={databasesQuery.isFetching ? "加载中..." : "未找到匹配的数据库"}
            >
              {(option: string) => (
                <ComboboxItem key={option} value={option}>
                  <span className="min-w-0 flex-1 truncate">{option}</span>
                  <ComboboxItemIndicator />
                </ComboboxItem>
              )}
            </ComboboxContent>
          </Combobox>
        </label>
        {schemaMode ? (
          <label className="flex flex-col gap-1.5 text-sm">
            <span>Schema</span>
            <Select
              size="small"
              items={Object.fromEntries(schemas.map((item) => [item, item]))}
              value={schema}
              onValueChange={(value) => setSchema(String(value ?? ""))}
            >
              <SelectTrigger variant="outlined">
                <SelectValue placeholder="选择 Schema" />
              </SelectTrigger>
              <SelectContent>
                {schemas.map((item) => (
                  <SelectItem key={item} value={item}>
                    <SelectItemText>{item}</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </label>
        ) : null}
        <label className="flex flex-col gap-1.5 text-sm">
          <span>数据表</span>
          <Combobox<string>
            size="small"
            items={tableOptions}
            value={tableName}
            onValueChange={(value) => {
              if (value) chooseTable(String(value));
            }}
          >
            <ComboboxInput
              variant="outlined"
              aria-label="数据表"
              placeholder={tablesQuery.isFetching ? "加载中..." : "搜索并选择数据表"}
            />
            <ComboboxContent
              emptyText={tablesQuery.isFetching ? "加载中..." : "未找到匹配的数据表"}
            >
              {(option: string) => {
                const table = tables.find((item) => item.name === option);
                return (
                  <ComboboxItem key={option} value={option}>
                    <span
                      className="min-w-0 flex-1 truncate"
                      title={table?.remarks ? `${option} · ${table.remarks}` : option}
                    >
                      {table?.remarks ? `${option} · ${table.remarks}` : option}
                    </span>
                    <ComboboxItemIndicator />
                  </ComboboxItem>
                );
              }}
            </ComboboxContent>
          </Combobox>
        </label>
      </div>

      {tablesQuery.isError ? (
        <Alert>
          <span>
            表列表加载失败：{(tablesQuery.error as Error)?.message || "请检查数据源连通性"}
          </span>
        </Alert>
      ) : null}

      {tableName ? (
        <>
          <div>
            <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
              <span className="flex items-center gap-2 text-sm font-medium">
                返回字段
                <Badge tone="neutral">
                  {selectedColumns.length}/{columns.length}
                </Badge>
              </span>
              <div className="flex gap-1.5">
                <Button
                  size="sm"
                  variant="secondary"
                  onClick={() => setSelectedColumns(columns.map((column) => column.name))}
                >
                  全选
                </Button>
                <Button size="sm" variant="secondary" onClick={() => setSelectedColumns([])}>
                  清空
                </Button>
              </div>
            </div>
            {columnsQuery.isError ? (
              <Alert className="mb-2">
                <span>
                  字段加载失败：{(columnsQuery.error as Error)?.message || "请检查数据源连通性"}
                </span>
              </Alert>
            ) : null}
            <div className="grid max-h-56 grid-cols-1 gap-1.5 overflow-y-auto rounded border border-black/5 p-2 md:grid-cols-2">
              {columns.map((column) => (
                <label key={column.name} className="flex items-center gap-2 text-xs">
                  <input
                    type="checkbox"
                    checked={selectedColumns.includes(column.name)}
                    onChange={(event) => toggleColumn(column.name, event.target.checked)}
                  />
                  <span className="font-mono">{column.name}</span>
                  {column.typeName ? (
                    <span className="text-[11px] text-black/40">{column.typeName}</span>
                  ) : null}
                  {column.primaryKey ? <Badge tone="warning">PK</Badge> : null}
                  {column.remarks ? (
                    <span className="truncate text-[11px] text-black/40">{column.remarks}</span>
                  ) : null}
                </label>
              ))}
              {!columnsQuery.isPending && columns.length === 0 ? (
                <div className="text-xs text-black/45">未读取到字段信息</div>
              ) : null}
            </div>
          </div>

          <div>
            <div className="mb-2 flex items-center justify-between">
              <span className="text-sm font-medium">过滤条件</span>
              <Button
                size="sm"
                variant="secondary"
                onClick={addCondition}
                isDisabled={!columns.length}
              >
                添加条件
              </Button>
            </div>
            <div className="flex flex-col gap-2">
              {conditions.map((row) => (
                <div key={row.id} className="grid grid-cols-12 items-center gap-2">
                  <div className="col-span-4">
                    <Select
                      size="small"
                      items={columnItems}
                      value={row.column}
                      onValueChange={(value) => {
                        const column = String(value ?? "");
                        updateCondition(row.id, {
                          column,
                          paramName: safeParamName(
                            column,
                            conditions.filter((item) => item.id !== row.id),
                          ),
                        });
                      }}
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue placeholder="选择字段" />
                      </SelectTrigger>
                      <SelectContent>
                        {columns.map((column) => (
                          <SelectItem key={column.name} value={column.name}>
                            <SelectItemText>{column.name}</SelectItemText>
                            <SelectItemIndicator />
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                  <div className="col-span-2">
                    <Select
                      size="small"
                      items={OPERATOR_ITEMS}
                      value={row.operator}
                      onValueChange={(value) =>
                        updateCondition(row.id, { operator: String(value) as ConditionOperator })
                      }
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        {Object.entries(OPERATOR_ITEMS).map(([value, label]) => (
                          <SelectItem key={value} value={value}>
                            <SelectItemText>{label}</SelectItemText>
                            <SelectItemIndicator />
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                  <div className="col-span-4">
                    <Input
                      size="small"
                      variant="outlined"
                      placeholder="参数名"
                      value={row.paramName}
                      onChange={(event) =>
                        updateCondition(row.id, { paramName: event.target.value })
                      }
                    />
                  </div>
                  <div className="col-span-2">
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={() =>
                        setConditions((current) => current.filter((item) => item.id !== row.id))
                      }
                    >
                      移除
                    </Button>
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
            <label className="flex flex-col gap-1.5 text-sm">
              <span>排序字段</span>
              <Select
                size="small"
                items={sortItems}
                value={sortColumn || "__NONE__"}
                onValueChange={(value) => {
                  const next = String(value ?? "__NONE__");
                  setSortColumn(next === "__NONE__" ? "" : next);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {Object.entries(sortItems).map(([value, label]) => (
                    <SelectItem key={value} value={value}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </label>
            <label className="flex flex-col gap-1.5 text-sm">
              <span>排序方向</span>
              <Select
                size="small"
                items={{ ASC: "升序 ASC", DESC: "降序 DESC" }}
                value={sortDirection}
                onValueChange={(value) => setSortDirection(String(value) as "ASC" | "DESC")}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="ASC">
                    <SelectItemText>升序 ASC</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  <SelectItem value="DESC">
                    <SelectItemText>降序 DESC</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                </SelectContent>
              </Select>
            </label>
          </div>

          {error ? (
            <Alert>
              <span>{error}</span>
            </Alert>
          ) : null}
          <div className="rounded border border-black/5 bg-black/[0.02] p-3">
            <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs font-medium">生成 SQL 预览</span>
              <Button size="sm" variant="primary" onClick={apply} isDisabled={Boolean(error)}>
                应用到 SQL 编辑器
              </Button>
            </div>
            <pre className="overflow-auto whitespace-pre-wrap break-all text-xs">
              {generatedSql || "请选择数据表"}
            </pre>
          </div>
        </>
      ) : null}
    </div>
  );
}
