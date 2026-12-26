import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Button,
  Dialog,
  DialogContent,
  DialogDescription,
  DialogTitle,
  Field,
  FieldLabel,
  Modal,
  Radio,
  RadioGroup,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  toast,
} from "@yak-ops/yak-ui";
import { Copy, Send } from "lucide-react";

import {
  dimensionModelingApi,
  type DimensionFieldRecord,
  type DimensionTableRecord,
  type DorisPublishRecord,
  type DorisPublishRequest,
  type DorisTableModel,
} from "@/service/data-modeling/models/dimension-modeling";
import { listDataSources } from "@/service/datasource";
import { SqlCodeEditor } from "@/app/data-development/task-editor/sql/sql-code-editor";
import { copyTextToClipboard } from "@/utils/clipboard";

type Props = {
  reviewRevision?: string;
  onApprove?: (request: DorisPublishRequest) => Promise<void>;
  approvedTarget?: { targetSource?: number; targetModel?: DorisTableModel; targetReplicas?: number };
  projectCode: string;
  tableId: string;
  tableType: string;
  modelName?: string;
  fields: DimensionFieldRecord[];
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onModelUpdated: (record: DimensionTableRecord) => void;
};

type SelectOption = {
  value: string;
  label: string;
};

const HORIZONTAL_FIELD_CLASS = "grid grid-cols-[104px_minmax(0,1fr)] items-start !gap-3";

function FormSelect({
  value,
  options,
  placeholder,
  disabled,
  onChange,
}: {
  value: string;
  options: SelectOption[];
  placeholder?: string;
  disabled?: boolean;
  onChange: (value: string) => void;
}) {
  const items = Object.fromEntries(options.map((option) => [option.value, option.label]));
  return (
    <Select<string>
      size="small"
      items={items}
      value={value || null}
      disabled={disabled}
      onValueChange={(nextValue) => onChange(String(nextValue || ""))}
    >
      <SelectTrigger variant="outlined" className="w-full">
        <SelectValue placeholder={placeholder} />
      </SelectTrigger>
      <SelectContent emptyContent={options.length ? undefined : "暂无可选项"}>
        {options.map((option) => (
          <SelectItem key={option.value} value={option.value}>
            <SelectItemText>{option.label}</SelectItemText>
            <SelectItemIndicator />
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : "DDL 预览失败";
}

function planLabel(preview?: DorisPublishRecord) {
  if (!preview) return "等待预览";
  if (!preview.targetTableExists) return "创建表";
  if (preview.publishMode === "DROP_RECREATE") return "需要重建";
  if (preview.noChanges) return "无需变更";
  return "增量变更";
}

export function DorisPublishModal({
  reviewRevision,
  onApprove,
  approvedTarget,
  projectCode,
  tableId,
  tableType,
  modelName,
  fields,
  open,
  onOpenChange,
  onModelUpdated,
}: Props) {
  const client = useQueryClient();
  const enabled = open && Boolean(projectCode && tableId && tableType !== "DIM");

  const datasourceQuery = useQuery({
    queryKey: ["datasources", "doris-publish", projectCode],
    queryFn: () => listDataSources({ pageNo: 1, pageSize: 100, dbType: "DORIS" }),
    enabled,
  });

  const bound = Boolean(approvedTarget?.targetSource);
  const [datasourceId, setDatasourceId] = useState(String(approvedTarget?.targetSource || ""));
  const [tableModel, setTableModel] = useState<DorisTableModel>(approvedTarget?.targetModel || "UNIQUE");
  const [replicationMode, setReplicationMode] = useState<"AUTO" | "MANUAL">(approvedTarget?.targetReplicas ? "MANUAL" : "AUTO");
  const [replicationNum, setReplicationNum] = useState(String(approvedTarget?.targetReplicas || 1));
  const [busy, setBusy] = useState(false);
  const [confirmDestructiveOpen, setConfirmDestructiveOpen] = useState(false);
  const [publishSuccess, setPublishSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (!open) {
      setConfirmDestructiveOpen(false);
      setPublishSuccess(null);
    }
  }, [open, tableId]);

  const physicalFields = useMemo(() => fields.filter((field) => field.id), [fields]);
  const fieldSignature = useMemo(
    () => physicalFields.map((field) => [
      field.id,
      field.fieldName,
      field.dataType,
      field.length,
      field.fieldPrecision,
      field.fieldScale,
      field.datetimePrecision,
      field.primaryFlag,
      field.notNull,
    ].join(":")).join("|"),
    [physicalFields],
  );

  useEffect(() => {
    setPublishSuccess(null);
  }, [datasourceId, tableModel, replicationMode, replicationNum, fieldSignature]);

  const dorisSources = useMemo(
    () => (datasourceQuery.data?.totalList || []).filter((source) => source.dbType === "DORIS"),
    [datasourceQuery.data?.totalList],
  );
  const datasourceOptions = useMemo<SelectOption[]>(
    () => dorisSources.map((source) => ({
      value: String(source.id),
      label: String(source.name || source.id),
    })),
    [dorisSources],
  );

  useEffect(() => {
    if (bound || !open || !datasourceOptions.length) return;
    setDatasourceId((current) =>
      datasourceOptions.some((option) => option.value === current)
        ? current
        : datasourceOptions[0].value,
    );
  }, [bound, open, datasourceOptions]);

  const previewQuery = useQuery({
    queryKey: [
      "modeling",
      "doris-publish-preview",
      projectCode,
      tableId,
      datasourceId,
      tableModel,
      replicationMode,
      replicationNum,
      fieldSignature,
      reviewRevision,
    ],
    queryFn: () => dimensionModelingApi.previewDorisDdl(projectCode, tableId, {
      reviewRevision,
      datasourceId: Number(datasourceId),
      tableModel,
      replicationNum: replicationMode === "MANUAL" ? Number(replicationNum) : null,
    }),
    enabled: enabled && Boolean(datasourceId) && physicalFields.length > 0,
    retry: false,
  });

  const preview = previewQuery.data as DorisPublishRecord | undefined;
  const previewError = previewQuery.isError ? errorMessage(previewQuery.error) : "";

  const copyDdl = async () => {
    if (!preview?.ddl_content) return;
    try {
      await copyTextToClipboard(preview.ddl_content);
      toast.success("DDL 已复制");
    } catch {
      toast.warning("复制失败");
    }
  };

  const publish = async (confirmedDestructive = false) => {
    if (busy) return;
    if (!datasourceId || !physicalFields.length || tableType === "DIM") return;
    if (previewQuery.isFetching || previewQuery.isError || !preview?.ddl_content) {
      toast.warning(previewError || "DDL 预览尚未完成");
      return;
    }
    if (!onApprove && preview.requiresConfirmation && !confirmedDestructive) {
      setConfirmDestructiveOpen(true);
      return;
    }

    const payload: DorisPublishRequest = {
      datasourceId: Number(datasourceId),
      tableModel,
      replicationNum: replicationMode === "MANUAL" ? Number(replicationNum) : null,
      confirmDestructive: confirmedDestructive,
      confirmedDdlHash: preview.ddlHash,
      versionNumber: preview.versionNumber,
    };

    setBusy(true);
    setPublishSuccess(null);
    try {
      if (onApprove) {
        await onApprove(payload);
        return;
      }
      const result = await dimensionModelingApi.publishDoris(projectCode, tableId, payload);
      setConfirmDestructiveOpen(false);
      await client.invalidateQueries({
        queryKey: ["modeling", "doris-publish-history", projectCode, tableId],
      });
      if (result.status === "SUCCESS") {
        try {
          onModelUpdated(await dimensionModelingApi.getById(projectCode, tableId));
        } catch {
          // The publish record is already persisted.
        }
        const message = result.noChanges ? "物理结构已是最新" : "发布成功";
        setPublishSuccess(message);
        toast.success(message);
        void previewQuery.refetch();
      } else if (result.status === "VERIFY_FAILED") {
        toast.warning("DDL 已执行，结构校验未通过。请查看发布记录。");
        void previewQuery.refetch();
      } else {
        toast.warning(result.errorMessage || "发布失败，请查看发布记录");
      }
    } catch (error) {
      setConfirmDestructiveOpen(false);
      toast.warning(error instanceof Error ? error.message : "Doris 发布失败");
      await client.invalidateQueries({
        queryKey: ["modeling", "doris-publish-history", projectCode, tableId],
      });
      void previewQuery.refetch();
    } finally {
      setBusy(false);
    }
  };

  const canPublish = enabled
    && !busy
    && !datasourceQuery.isPending
    && !datasourceQuery.isError
    && Boolean(datasourceId)
    && physicalFields.length > 0
    && !previewQuery.isFetching
    && !previewQuery.isError
    && Boolean(preview?.ddl_content);

  const previewPlaceholder = !datasourceId
    ? "请选择 Doris 数据源"
    : previewQuery.isFetching
      ? "正在生成 DDL..."
      : previewError || "暂无预览";

  const destructiveMessage = preview?.publishMode === "DROP_RECREATE"
    ? "将重建目标表，原有数据会被清空。"
    : `将删除字段：${preview?.droppedColumns?.join("、") || ""}。字段数据无法恢复。`;

  return (
    <>
      <Modal
        open={open}
        centered
        width={960}
        maskClosable={false}
        title={
          <div className="flex min-w-0 items-center gap-2">
            <span>{onApprove ? "审核发布目标 · 通过后仍需手动发布" : "发布到 Doris"}</span>
            <span className="truncate text-xs font-normal text-[var(--yak-components-muted-text)]">
              {modelName || tableId}
            </span>
          </div>
        }
        bodyClassName="py-4"
        onClose={() => {
          if (!busy) onOpenChange(false);
        }}
        footer={
          <>
            <Button size="sm" variant="secondary" isDisabled={busy} onClick={() => onOpenChange(false)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="primary"
              isDisabled={!canPublish}
              isPending={busy}
              onClick={() => void publish()}
            >
              <Send size={14} />
              {onApprove ? "确认审核通过" : "发布"}
            </Button>
          </>
        }
      >
        <div className="space-y-4">
          {publishSuccess ? (
            <Alert className="flex flex-wrap items-center justify-between gap-3">
              <span>{publishSuccess}，可立即为该维度表配置数据质量监控。</span>
              <Link
                to={`/data-quality/monitors/new?dimensionTableId=${encodeURIComponent(tableId)}`}
                onClick={() => onOpenChange(false)}
                className="inline-flex h-7 items-center rounded border border-[var(--yak-components-control-border)] px-3 text-xs text-[var(--yak-components-panel-text)] hover:bg-[var(--yak-color-hover)]"
              >
                配置数据质量
              </Link>
            </Alert>
          ) : null}
          <section className="space-y-3">
            <Field className={HORIZONTAL_FIELD_CLASS}>
              <FieldLabel required className="pt-1 text-xs">Doris 表类型</FieldLabel>
              <RadioGroup
                aria-label="Doris 表类型"
                value={tableModel}
                disabled={bound}
                onValueChange={(value) => setTableModel(String(value) as DorisTableModel)}
                className="flex flex-wrap items-center gap-5 pt-1"
              >
                <label htmlFor="doris-table-model-unique" className="inline-flex cursor-pointer items-center gap-2 text-xs">
                  <Radio id="doris-table-model-unique" value="UNIQUE" />
                  <span>主键表</span>
                </label>
                <label htmlFor="doris-table-model-duplicate" className="inline-flex cursor-pointer items-center gap-2 text-xs">
                  <Radio id="doris-table-model-duplicate" value="DUPLICATE" />
                  <span>明细表</span>
                </label>
              </RadioGroup>
            </Field>

            <Field className={HORIZONTAL_FIELD_CLASS}>
              <FieldLabel required className="pt-1.5 text-xs">Doris 数据源</FieldLabel>
              <div className="min-w-0">
                <FormSelect
                  value={datasourceId}
                  options={datasourceOptions}
                  placeholder={datasourceQuery.isPending ? "正在加载..." : "请选择数据源"}
                  disabled={bound || busy || datasourceQuery.isPending || datasourceQuery.isError}
                  onChange={setDatasourceId}
                />
                {datasourceQuery.isError ? (
                  <Button size="sm" variant="ghost" className="mt-1 !h-5 !px-0 text-xs" onClick={() => void datasourceQuery.refetch()}>
                    加载失败，重新加载
                  </Button>
                ) : !datasourceQuery.isPending && !datasourceOptions.length ? (
                  <p className="mb-0 mt-1 text-xs text-[var(--yak-components-muted-text)]">
                    暂无 Doris 数据源
                    <Link to="/data-source" className="ml-1 font-medium text-[var(--yak-color-primary)] hover:underline">
                      去配置
                    </Link>
                  </p>
                ) : null}
              </div>
            </Field>
          </section>

          {preview ? (
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1 rounded-md bg-[var(--yak-components-muted-bg)] px-3 py-2 text-xs">
              <span className="font-medium">{planLabel(preview)}</span>
              {preview.addedColumns?.length ? <span>新增 {preview.addedColumns.length} 个字段</span> : null}
              {preview.droppedColumns?.length ? <span>删除 {preview.droppedColumns.length} 个字段</span> : null}
            </div>
          ) : null}

          {(!preview?.targetTableExists || preview?.publishMode === "DROP_RECREATE") ? (
            <section className="space-y-3">
              <Field className={HORIZONTAL_FIELD_CLASS}>
                <FieldLabel className="pt-1 text-xs">副本策略</FieldLabel>
                <RadioGroup
                  aria-label="Doris 副本策略"
                  value={replicationMode}
                  disabled={bound}
                  onValueChange={(value) => setReplicationMode(String(value) as "AUTO" | "MANUAL")}
                  className="flex flex-wrap items-center gap-5 pt-1"
                >
                  <label htmlFor="doris-replication-auto" className="inline-flex cursor-pointer items-center gap-2 text-xs">
                    <Radio id="doris-replication-auto" value="AUTO" />
                    <span>自动适配</span>
                  </label>
                  <label htmlFor="doris-replication-manual" className="inline-flex cursor-pointer items-center gap-2 text-xs">
                    <Radio id="doris-replication-manual" value="MANUAL" />
                    <span>手动指定</span>
                  </label>
                </RadioGroup>
              </Field>
              {replicationMode === "MANUAL" ? (
                <Field className={HORIZONTAL_FIELD_CLASS}>
                  <FieldLabel className="pt-1.5 text-xs">副本数</FieldLabel>
                  <FormSelect
                    value={replicationNum}
                    options={[
                      { value: "1", label: "1 个副本" },
                      { value: "2", label: "2 个副本" },
                      { value: "3", label: "3 个副本" },
                    ]}
                    placeholder="请选择副本数"
                    disabled={bound || busy}
                    onChange={setReplicationNum}
                  />
                </Field>
              ) : null}
            </section>
          ) : null}

          <section className="space-y-2">
            <div className="flex items-center justify-between gap-2">
              <h3 className="m-0 text-xs font-medium text-[var(--yak-components-field-label)]">DDL 预览</h3>
              <Button size="sm" variant="ghost" isDisabled={!preview?.ddl_content} onClick={() => void copyDdl()}>
                <Copy size={13} />
                复制
              </Button>
            </div>
            <div className="relative overflow-hidden rounded-md border border-[var(--yak-components-panel-border)] bg-white">
              <SqlCodeEditor
                value={preview?.ddl_content || ""}
                readOnly
                onChange={() => undefined}
                resizable={{ initialHeight: 300, minHeight: 220, maxHeight: 560 }}
              />
              {!preview?.ddl_content ? (
                <div className="pointer-events-none absolute inset-0 flex items-center justify-center bg-white/90 px-4 text-xs text-[var(--yak-components-muted-text)]">
                  {previewPlaceholder}
                </div>
              ) : null}
            </div>
            {tableType === "DIM" ? (
              <p className="mb-0 text-xs text-[var(--yak-components-danger-text)]">逻辑维度不支持发布为物理表。</p>
            ) : !physicalFields.length ? (
              <p className="mb-0 text-xs text-[var(--yak-components-danger-text)]">请先完成字段管理并提交模型。</p>
            ) : null}
          </section>
        </div>
      </Modal>

      <Dialog
        open={confirmDestructiveOpen}
        onOpenChange={(nextOpen) => {
          if (!busy) setConfirmDestructiveOpen(nextOpen);
        }}
      >
        <DialogContent className="w-[440px]">
          <DialogTitle className="text-base font-semibold">确认发布？</DialogTitle>
          <DialogDescription className="mt-3 text-sm leading-6 text-[var(--yak-components-muted-text)]">
            {destructiveMessage}
          </DialogDescription>
          <div className="mt-6 flex justify-end gap-2">
            <Button size="sm" variant="secondary" isDisabled={busy} onClick={() => setConfirmDestructiveOpen(false)}>
              取消
            </Button>
            <Button size="sm" variant="danger" isPending={busy} onClick={() => void publish(true)}>
              确认发布
            </Button>
          </div>
        </DialogContent>
      </Dialog>
    </>
  );
}
