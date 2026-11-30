import { Button, Checkbox, Field, FieldLabel, Input, Modal } from "@yak-ops/yak-ui";
import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { COMMON_DB_OPTIONS, normalizeDataSourceType } from "@/app/datasource/constants";
import DatabaseIcons from "@/app/datasource/icons/DatabaseIcons";
import { useAuth } from "@/hooks/use-auth";
import {
  createPipelineDefinition,
  setPipelineSteps,
} from "@/service/data-sync/native-pipeline";
import {
  getDataSyncCapabilities,
  type DataSyncScope,
  type DataSyncStep,
  type DataSyncType,
} from "@/service/data-sync";
import {
  nativeDraftKey,
  readNativeDraft,
  writeNativeDraft,
  type NativeSyncDraft,
} from "@/service/data-sync/native-draft";
import { DataSyncSearchableSelect } from "../components/searchable-select";

const COMMON_DB_OPTIONS_WITH_ICONS = COMMON_DB_OPTIONS.map((option) => ({
  ...option,
  icon: <DatabaseIcons dbType={option.value} width="16px" height="16px" />,
}));

const SCOPE_OPTIONS = [
  { value: "DATABASE", label: "整库同步" },
  { value: "MULTI_TABLE", label: "多表同步" },
  { value: "SINGLE_TABLE", label: "单表同步" },
];

export function CreateSyncTaskDialog({ onClose }: { onClose: () => void }) {
  const { currentUser } = useAuth();
  const key = nativeDraftKey(currentUser!.id);
  const previous = useRef(readNativeDraft(key));
  const initialSyncType: DataSyncType =
    previous.current?.syncType ||
    (previous.current?.definition.source.type === "jdbc" ? "OFFLINE" : "REALTIME");
  const [syncType, setSyncType] = useState<DataSyncType>(initialSyncType);
  const [sourceType, setSourceType] = useState(previous.current?.sourceType || "MYSQL");
  const [targetType, setTargetType] = useState(previous.current?.targetType || "MYSQL");
  const [scope, setScope] = useState<DataSyncScope>(previous.current?.scope || "DATABASE");
  const [steps, setSteps] = useState<DataSyncStep[]>(
    previous.current?.steps ||
      (initialSyncType === "OFFLINE"
        ? ["SCHEMA", "FULL"]
        : ["SCHEMA", "FULL", "INCREMENTAL"]),
  );
  const [name, setName] = useState(previous.current?.name || "");
  const navigate = useNavigate();
  const capabilitiesQuery = useQuery({
    queryKey: ["data-sync-capabilities", currentUser?.id],
    queryFn: getDataSyncCapabilities,
    enabled: Boolean(currentUser?.id),
  });

  const capabilities = capabilitiesQuery.data;
  const allowedSourceTypes = syncType === "REALTIME"
    ? capabilities?.realtimeSourceTypes ?? []
    : capabilities?.offlineSourceTypes ?? [];
  const normalizedSourceTypes = allowedSourceTypes.map(normalizeDataSourceType);
  const allowedSourceTypesKey = normalizedSourceTypes.join("|");
  const normalizedSinkTypes = (capabilities?.sinkTypes ?? []).map(normalizeDataSourceType);
  const sourceOptions = COMMON_DB_OPTIONS_WITH_ICONS.filter((option) =>
    normalizedSourceTypes.includes(option.value),
  );
  const targetOptions = COMMON_DB_OPTIONS_WITH_ICONS.filter((option) =>
    normalizedSinkTypes.includes(option.value),
  );
  const supported = Boolean(
    capabilities &&
      normalizedSourceTypes.includes(normalizeDataSourceType(sourceType)) &&
      normalizedSinkTypes.includes(normalizeDataSourceType(targetType)),
  );
  const ready = supported && (
    syncType === "OFFLINE"
      ? steps.includes("FULL") && !steps.includes("INCREMENTAL")
      : steps.includes("INCREMENTAL")
  );

  useEffect(() => {
    const sourceTypes = allowedSourceTypesKey.split("|").filter(Boolean);
    if (sourceTypes.length && !sourceTypes.includes(sourceType)) {
      setSourceType(sourceTypes[0]);
    }
  }, [allowedSourceTypesKey, sourceType]);

  const changeSyncType = (value: DataSyncType) => {
    setSyncType(value);
    setSteps(value === "OFFLINE"
      ? ["SCHEMA", "FULL"]
      : ["SCHEMA", "FULL", "INCREMENTAL"]);
  };

  const changeRealtimeStrategy = (strategy: "FULL_INCREMENTAL" | "INCREMENTAL_ONLY") => {
    setSteps(strategy === "FULL_INCREMENTAL"
      ? ["SCHEMA", "FULL", "INCREMENTAL"]
      : ["SCHEMA", "INCREMENTAL"]);
  };

  const next = () => {
    if (!ready || !name.trim()) return;
    const connector = syncType === "REALTIME" ? "mysql" : "jdbc";
    const canReuse = Boolean(
      previous.current &&
      previous.current.syncType === syncType &&
      previous.current.sourceType === sourceType &&
      previous.current.targetType === targetType &&
      previous.current.scope === scope,
    );
    const definition = canReuse
      ? setPipelineSteps(previous.current!.definition, steps, connector)
      : createPipelineDefinition(steps, connector);
    const draft: NativeSyncDraft = {
      name: name.trim(),
      remark: previous.current?.remark || "",
      syncType,
      sourceType,
      targetType,
      scope,
      steps,
      definition,
    };
    writeNativeDraft(key, draft);
    onClose();
    navigate(
      scope === "DATABASE"
        ? "/data-sync/new/database"
        : scope === "MULTI_TABLE"
          ? "/data-sync/new/multi-table"
          : "/data-sync/new/single-table",
      { state: { draftKey: key } },
    );
  };

  const modeButtonClass = (selected: boolean) =>
    [
      "flex min-h-[68px] flex-col items-start justify-center rounded-md border px-3 py-2 text-left transition-colors",
      selected
        ? "border-[var(--yak-color-primary)] bg-[var(--yak-color-hover)]"
        : "border-[var(--yak-components-panel-border)] hover:bg-[var(--yak-color-hover)]",
    ].join(" ");

  return (
    <Modal
      open
      centered
      width={560}
      title="新建同步任务"
      onClose={onClose}
      footer={
        <>
          <Button variant="secondary" size="sm" onClick={onClose}>取消</Button>
          <Button
            size="sm"
            variant="primary"
            isDisabled={!ready || !name.trim()}
            onClick={next}
          >
            下一步
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <Field className="grid grid-cols-[104px_minmax(0,1fr)] items-start !gap-3">
          <FieldLabel required className="pt-1">同步模式</FieldLabel>
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              aria-pressed={syncType === "REALTIME"}
              className={modeButtonClass(syncType === "REALTIME")}
              onClick={() => changeSyncType("REALTIME")}
            >
              <span className="text-sm font-medium">实时同步</span>
              <span className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
                CDC 持续捕获增量数据
              </span>
            </button>
            <button
              type="button"
              aria-pressed={syncType === "OFFLINE"}
              className={modeButtonClass(syncType === "OFFLINE")}
              onClick={() => changeSyncType("OFFLINE")}
            >
              <span className="text-sm font-medium">离线同步</span>
              <span className="mt-1 text-xs text-[var(--yak-components-muted-text)]">
                JDBC 批量读取，一次性执行
              </span>
            </button>
          </div>
        </Field>

        <Field className="grid grid-cols-[104px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel required>数据来源类型</FieldLabel>
          <DataSyncSearchableSelect
            value={sourceType || null}
            options={sourceOptions}
            disabled={capabilitiesQuery.isPending || sourceOptions.length === 0}
            placeholder={capabilitiesQuery.isPending ? "正在加载连接器能力" : "请选择来源类型"}
            onValueChange={setSourceType}
          />
        </Field>

        <Field className="grid grid-cols-[104px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel required>数据去向类型</FieldLabel>
          <DataSyncSearchableSelect
            value={targetType || null}
            options={targetOptions}
            disabled={capabilitiesQuery.isPending || targetOptions.length === 0}
            placeholder="请选择去向类型"
            onValueChange={setTargetType}
          />
        </Field>

        <Field className="grid grid-cols-[104px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel required>同步范围</FieldLabel>
          <DataSyncSearchableSelect
            value={scope}
            options={SCOPE_OPTIONS}
            placeholder="请选择同步范围"
            onValueChange={(value) => setScope(value as DataSyncScope)}
          />
        </Field>

        <Field className="grid grid-cols-[104px_minmax(0,1fr)] items-start !gap-3">
          <FieldLabel required className="pt-1.5">同步步骤</FieldLabel>
          <div className="space-y-1.5">
            <div className="flex min-h-8 items-center gap-5 text-sm text-[var(--yak-components-field-label)]">
              <label className="flex items-center gap-2">
                <Checkbox checked disabled aria-label="结构迁移" />
                <span>结构迁移</span>
              </label>
              {syncType === "OFFLINE" ? (
                <label className="flex items-center gap-2">
                  <Checkbox checked disabled aria-label="全量同步" />
                  <span>全量同步</span>
                </label>
              ) : (
                <div className="grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    aria-pressed={steps.includes("FULL")}
                    className={modeButtonClass(steps.includes("FULL"))}
                    onClick={() => changeRealtimeStrategy("FULL_INCREMENTAL")}
                  >
                    <span className="text-xs font-medium">全量 + 增量</span>
                    <span className="mt-1 text-[11px] text-[var(--yak-components-muted-text)]">先全量，再持续捕获变更</span>
                  </button>
                  <button
                    type="button"
                    aria-pressed={!steps.includes("FULL")}
                    className={modeButtonClass(!steps.includes("FULL"))}
                    onClick={() => changeRealtimeStrategy("INCREMENTAL_ONLY")}
                  >
                    <span className="text-xs font-medium">仅增量</span>
                    <span className="mt-1 text-[11px] text-[var(--yak-components-muted-text)]">从最新位点开始捕获变更</span>
                  </button>
                </div>
              )}
            </div>
            <div className="text-xs text-[var(--yak-components-muted-text)]">
              {syncType === "OFFLINE"
                ? "离线任务固定执行一次全量读取，完成后结束。"
                : "实时任务选择全量加增量，或仅从最新位点开始增量同步。"}
            </div>
          </div>
        </Field>

        <Field className="grid grid-cols-[104px_minmax(0,1fr)] items-center !gap-3">
          <FieldLabel required>名称</FieldLabel>
          <Input
            size="small"
            variant="outlined"
            maxLength={128}
            value={name}
            placeholder="同步任务名称"
            onChange={(event) => setName(event.target.value)}
          />
        </Field>

        {capabilitiesQuery.isError ? (
          <div className="text-xs text-[var(--yak-components-danger-text)]">
            同步连接器能力加载失败，请关闭弹窗后重试。
          </div>
        ) : null}
      </div>
    </Modal>
  );
}
