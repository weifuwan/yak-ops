import { useQuery } from "@tanstack/react-query";
import { Button, Input, Modal, Skeleton, Textarea } from "@yak-ops/yak-ui";
import { lazy, Suspense, useState } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { getWorkspaceMembers } from "@/service/workspace";
import {
  listQualityTags,
  type DataQualityTable,
  type DataQualityTag,
} from "@/service/data-quality";
import { QualitySelect } from "../../components/quality-list-search";
import { TagAssignmentModal, TagBadges, TagManagementModal } from "../../components/quality-tags";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { EditorField } from "./components/editor-field";

const SqlCodeEditor = lazy(() =>
  import("@/app/components/sql-code-editor").then((m) => ({ default: m.SqlCodeEditor })),
);
const link = "cursor-pointer text-[var(--yak-color-primary)] hover:underline";
function DataRange({
  table,
  value,
  onChange,
}: {
  table: DataQualityTable;
  value: string;
  onChange: (next: string) => void;
}) {
  const [preview, setPreview] = useState(false);
  const name = [table.databaseName, table.targetTable]
    .filter(Boolean)
    .map((part) => "`" + part!.replaceAll("`", "``") + "`")
    .join(".");
  return (
    <EditorField label="数据范围" align="start">
      <div className="flex min-h-7 flex-wrap items-center gap-x-3 gap-y-1">
        <span className="inline-flex items-center gap-2">
          <span className="size-3 rounded-full border-[3px] border-[var(--yak-color-primary)]" />按
          WHERE 条件设置范围
        </span>
        <span className="text-[var(--yak-components-muted-text)]">
          留空检查全表，条件中无需填写 WHERE
        </span>
      </div>
      <div className="mt-1 flex items-start gap-2">
        <div className="min-w-0 flex-1 overflow-hidden rounded-sm border border-[var(--yak-components-panel-border)] focus-within:border-[var(--yak-color-primary)]">
          <Suspense fallback={<Skeleton className="h-28" />}>
            <SqlCodeEditor
              value={value}
              readOnly={false}
              placeholder="请输入 SQL 条件表达式"
              onChange={onChange}
              resizable={{ initialHeight: 106, minHeight: 84, maxHeight: 340 }}
            />
          </Suspense>
        </div>
        <Button size="sm" variant="secondary" onClick={() => setPreview(true)}>
          预览
        </Button>
      </div>
      <p className="mt-1 text-[11px] leading-4 text-[var(--yak-components-muted-text)]">
        {"支持业务日期变量 ${bizdate}、${bizdate-1}、${bizdate:yyyy-MM-dd}"}
      </p>
      {preview && (
        <Modal open title="数据范围 · SQL 预览" onClose={() => setPreview(false)} width={700}>
          <pre className="max-h-80 overflow-auto rounded-sm bg-[var(--yak-color-surface)] p-4 font-mono text-xs leading-6 whitespace-pre-wrap break-all">{`SELECT *\nFROM ${name}${value.trim() ? "\nWHERE " + value.trim() : ""}`}</pre>
          <p className="mt-3 text-xs text-[var(--yak-components-muted-text)]">
            仅预览过滤范围，未连接 Doris。业务日期变量在运行时替换。
          </p>
        </Modal>
      )}
    </EditorField>
  );
}

function Tags({
  selected,
  onChange,
}: {
  selected: DataQualityTag[];
  onChange: (value: DataQualityTag[]) => void;
}) {
  const scope = useQualityScope();
  const [dialog, setDialog] = useState<"assign" | "manage">();
  const tags = useQuery({
    queryKey: qualityKeys.tags(scope),
    queryFn: ({ signal }) => listQualityTags(signal),
    enabled: !!scope,
  });
  const close = () => setDialog(undefined);
  return (
    <EditorField label="标签">
      <div className="flex min-h-7 flex-wrap items-center gap-3">
        <TagBadges tags={selected} />
        {tags.isError ? (
          <button type="button" className={link} onClick={() => void tags.refetch()}>
            加载失败，重试
          </button>
        ) : (
          <>
            <button
              type="button"
              className={link}
              disabled={tags.isPending}
              onClick={() => setDialog("assign")}
            >
              编辑标签
            </button>
            <button type="button" className={link} onClick={() => setDialog("manage")}>
              标签管理
            </button>
          </>
        )}
      </div>
      {dialog === "assign" && (
        <TagAssignmentModal
          open
          title="编辑监控标签"
          tags={tags.data ?? []}
          initialTagIds={selected.map((t) => t.id)}
          onClose={close}
          onSubmit={async (add, remove) => {
            const ids = new Set([...selected.map((t) => t.id), ...add]);
            remove.forEach((id) => ids.delete(id));
            onChange((tags.data ?? []).filter((t) => ids.has(t.id)));
          }}
        />
      )}
      {dialog === "manage" && <TagManagementModal open onClose={close} />}
    </EditorField>
  );
}

export function BasicSection({
  monitorName,
  owner,
  table,
  whereClause,
  description,
  tags,
  onTagsChange,
  onChange,
}: {
  monitorName: string;
  owner: string;
  table: DataQualityTable;
  whereClause: string;
  description: string;
  tags: DataQualityTag[];
  onTagsChange: (tags: DataQualityTag[]) => void;
  onChange: (patch: {
    monitorName?: string;
    owner?: string;
    whereClause?: string;
    description?: string;
  }) => void;
}) {
  const scope = useQualityScope();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const members = useQuery({
    queryKey: [...qualityKeys.all(scope), "members"],
    queryFn: () => getWorkspaceMembers(currentWorkspace!.id),
    enabled: !!scope,
    staleTime: 60_000,
    retry: false,
  });
  const names = new Set([
    currentUser?.userName ?? "",
    owner,
    ...(members.data ?? []).map((m) => m.userName),
  ]);
  names.delete("");
  return (
    <>
      <EditorField label="质量监控名称" required>
        <Input
          size="small"
          variant="outlined"
          aria-label="质量监控名称"
          value={monitorName}
          maxLength={100}
          placeholder="请输入质量监控名称"
          onChange={(e) => onChange({ monitorName: e.target.value })}
        />
      </EditorField>
      <EditorField label="质量监控负责人" required>
        {members.isError ? (
          <Input
            aria-label="质量监控负责人"
            size="small"
            variant="outlined"
            value={owner}
            maxLength={128}
            placeholder="成员列表加载失败，请输入负责人"
            onChange={(e) => onChange({ owner: e.target.value })}
          />
        ) : (
          <QualitySelect
            label="质量监控负责人"
            className="w-full"
            value={owner}
            onChange={(value) => onChange({ owner: value })}
            options={Array.from(names, (name) => [name, name] as const)}
          />
        )}
      </EditorField>
      <EditorField label="监控对象">
        <div className="flex min-h-6 flex-wrap items-center gap-2">
          <Link
            className={link}
            target="_blank"
            rel="noreferrer"
            to={`/data-quality/tables/${encodeURIComponent(table.dimensionTableId)}`}
          >
            {table.dimensionTableName || table.targetTable}
          </Link>
          <span className="rounded-sm bg-[var(--yak-color-surface)] px-2 py-0.5">Doris</span>
          <span className="text-[var(--yak-components-muted-text)]">
            {[table.datasourceName, table.databaseName, table.tableCnName]
              .filter(Boolean)
              .join(" / ")}
          </span>
        </div>
      </EditorField>
      <DataRange
        table={table}
        value={whereClause}
        onChange={(value) => onChange({ whereClause: value })}
      />
      <Tags selected={tags} onChange={onTagsChange} />
      <EditorField label="描述" align="start">
        <Textarea
          size="small"
          variant="outlined"
          aria-label="描述"
          rows={3}
          className="min-h-16"
          maxLength={500}
          placeholder="请输入监控说明"
          value={description}
          onValueChange={(value) => onChange({ description: String(value) })}
        />
      </EditorField>
    </>
  );
}
