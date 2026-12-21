import {
  Alert,
  Button,
  Input,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Textarea,
} from "@yak-ops/yak-ui";

import type { DataQualityTable } from "@/service/data-quality";
import { formatDateTime } from "../../../presentation";
import type { MonitorDraft } from "../model";
import { EditorField } from "./editor-field";

export function MonitorBasicSection({
  draft,
  tables,
  selectedTable,
  tableLoading,
  tableError,
  onRetryTable,
  disabled,
  onChange,
  onTableChange,
}: {
  draft: MonitorDraft;
  tables: DataQualityTable[];
  selectedTable?: DataQualityTable;
  tableLoading: boolean;
  tableError: boolean;
  onRetryTable: () => void;
  disabled?: boolean;
  onChange: (patch: Partial<MonitorDraft>) => void;
  onTableChange: (dimensionTableId: string) => void;
}) {
  const tableItems = Object.fromEntries(
    tables.map((table) => [
      table.dimensionTableId,
      `${table.dimensionTableName ?? table.dimensionTableId}${table.tableCnName ? ` · ${table.tableCnName}` : ""} (${table.datasourceName ?? "数据源"}/${table.databaseName ?? ""}.${table.targetTable})`,
    ]),
  );
  return (
    <SectionCard title="基本信息">
      <div className="space-y-3">
        <EditorField label="监控名称" required>
          <Input
            size="small"
            variant="outlined"
            value={draft.monitorName}
            maxLength={100}
            disabled={disabled}
            placeholder="请输入监控名称"
            onChange={(event) => onChange({ monitorName: event.target.value })}
          />
        </EditorField>
        <EditorField label="模型表" required>
          <Select<string>
            size="small"
            items={tableItems}
            value={draft.dimensionTableId || null}
            disabled={disabled}
            onValueChange={(value) => {
              if (value) onTableChange(value);
            }}
          >
            <SelectTrigger variant="outlined">
              <SelectValue placeholder="选择已发布模型" />
            </SelectTrigger>
            <SelectContent>
              {tables.map((table) => (
                <SelectItem key={table.dimensionTableId} value={table.dimensionTableId}>
                  <SelectItemText>
                    {table.dimensionTableName ?? table.dimensionTableId}
                    {table.tableCnName ? ` · ${table.tableCnName}` : ""}
                  </SelectItemText>
                  <SelectItemIndicator />
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </EditorField>
        {tableError ? (
          <Alert className="ml-[116px] flex flex-wrap items-center justify-between gap-2">
            <span>模型表元数据加载失败，请重试后再选择检查规则。</span>
            <Button size="sm" variant="secondary" onClick={onRetryTable}>
              重试
            </Button>
          </Alert>
        ) : tableLoading ? (
          <div className="ml-[116px] rounded-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-color-surface-muted)] px-3 py-2 text-xs text-[var(--yak-components-muted-text)]">
            正在加载模型表元数据...
          </div>
        ) : selectedTable ? (
          <div className="ml-[116px] rounded-md border border-[var(--yak-components-panel-border)] bg-[var(--yak-color-surface-muted)] px-3 py-2 text-xs leading-5 text-[var(--yak-components-muted-text)]">
            <div>
              物理目标：{selectedTable.datasourceName ?? `数据源 #${selectedTable.datasourceId}`}
              {" · "}
              {[selectedTable.databaseName, selectedTable.targetTable].filter(Boolean).join(".")}
            </div>
            <div>
              发布记录：{selectedTable.publishId}
              {selectedTable.publishVersionNumber
                ? ` · V${selectedTable.publishVersionNumber}`
                : ""}
              {" · "}
              {formatDateTime(selectedTable.publishTime)}
            </div>
          </div>
        ) : draft.dimensionTableId ? (
          <Alert className="ml-[116px]">
            当前模型表没有可用的成功发布记录，无法新建或刷新监控目标。
          </Alert>
        ) : null}
        <EditorField label="责任人">
          <Input
            size="small"
            variant="outlined"
            value={draft.owner}
            maxLength={100}
            disabled={disabled}
            placeholder="默认当前用户"
            onChange={(event) => onChange({ owner: event.target.value })}
          />
        </EditorField>
        <EditorField label="说明">
          <Textarea
            size="small"
            variant="outlined"
            rows={2}
            value={draft.description}
            maxLength={500}
            disabled={disabled}
            placeholder="可选"
            onValueChange={(value) => onChange({ description: String(value) })}
          />
        </EditorField>
        <EditorField label="数据范围" align="start">
          <Textarea
            size="small"
            variant="outlined"
            rows={2}
            value={draft.whereClause}
            disabled={disabled}
            placeholder="可选，安全的 WHERE 条件片段，例如 status = 'PAID'"
            onValueChange={(value) => onChange({ whereClause: String(value) })}
          />
        </EditorField>
      </div>
    </SectionCard>
  );
}
