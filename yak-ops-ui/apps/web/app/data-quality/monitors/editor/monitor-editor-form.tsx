import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Button, toast } from "@yak-ops/yak-ui";
import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";

import {
  createQualityMonitor,
  listAllQualityTables,
  updateQualityMonitor,
  type DataQualityMonitor,
  type DataQualityMonitorCompareDataset,
  type DataQualityMonitorPayload,
  type DataQualityRule,
  type DataQualityTable,
} from "@/service/data-quality";
import { listAlertChannels, listAlertGroups, parseAlertInstanceIds } from "@/service/alert";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { DEFAULT_ALERT_POLICY, DEFAULT_BLOCK_POLICY } from "../../presentation";
import { AddRulesModal } from "./add-rules-modal";
import { RuleEditorModal } from "../../rules/rule-editor-body";
import { BasicSection, CompareDatasetsSection, PolicySection, RulesSection } from "./form-sections";

export function MonitorEditorForm({
  monitor,
  initialRule,
  table,
}: {
  monitor?: DataQualityMonitor;
  initialRule?: DataQualityRule;
  table: DataQualityTable;
}) {
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [monitorName, setMonitorName] = useState(
    monitor?.monitorName ?? `${table.dimensionTableName ?? table.dimensionTableId}_质量监控`,
  );
  const [description, setDescription] = useState(monitor?.description ?? "");
  const [ownerName, setOwnerName] = useState(monitor?.ownerName ?? "");
  const [whereClause, setWhereClause] = useState(monitor?.whereClause ?? "");
  const [workerGroup, setWorkerGroup] = useState(monitor?.workerGroup ?? "default");
  const [selectedRules, setSelectedRules] = useState<DataQualityRule[]>(
    monitor?.rules ?? (initialRule ? [initialRule] : []),
  );
  const [compareDatasets, setCompareDatasets] = useState<DataQualityMonitorCompareDataset[]>(
    monitor?.compareDatasets ?? [],
  );
  const [blockEnforcementEnabled, setBlockEnforcementEnabled] = useState(
    Boolean(monitor?.blockEnforcementEnabled),
  );
  const [blockPolicy, setBlockPolicy] = useState<string[]>(
    monitor?.blockPolicy ?? DEFAULT_BLOCK_POLICY,
  );
  const [alertPolicy, setAlertPolicy] = useState<string[]>(
    monitor?.alertPolicy ?? DEFAULT_ALERT_POLICY,
  );
  const [alertGroupId, setAlertGroupId] = useState<number | null>(monitor?.alertGroupId ?? null);
  const [error, setError] = useState<string>();
  const [saving, setSaving] = useState(false);
  const [newRuleOpen, setNewRuleOpen] = useState(false);
  const [addExistingOpen, setAddExistingOpen] = useState(false);

  const publishedTablesQuery = useQuery({
    queryKey: ["data-quality", scope, "tables", "all", table.datasourceId],
    queryFn: ({ signal }) => listAllQualityTables({ datasourceId: table.datasourceId }, signal),
    enabled: Boolean(scope),
  });
  const compareTableOptions = useMemo(
    () =>
      (publishedTablesQuery.data ?? []).filter((item) => item.datasourceId === table.datasourceId),
    [publishedTablesQuery.data, table.datasourceId],
  );
  const alertResourcesQuery = useQuery({
    queryKey: ["data-quality", scope, "alert-resources"],
    queryFn: async () => {
      const [groups, channels] = await Promise.all([listAlertGroups(), listAlertChannels()]);
      return { groups, channels };
    },
    enabled: Boolean(scope),
  });
  const alertGroups = useMemo(() => {
    const channels = new Set(
      (alertResourcesQuery.data?.channels ?? []).map((channel) => channel.id),
    );
    return (alertResourcesQuery.data?.groups ?? [])
      .filter((group) =>
        parseAlertInstanceIds(group.alertInstanceIds).some((channelId) => channels.has(channelId)),
      )
      .map((group) => ({ id: group.id, name: group.groupName }));
  }, [alertResourcesQuery.data]);

  const backPath = monitor
    ? "/data-quality/monitors"
    : `/data-quality/tables/${encodeURIComponent(table.dimensionTableId)}?tab=monitors`;

  const save = async () => {
    if (!monitorName.trim()) {
      setError("请填写质量监控名称");
      return;
    }
    if (selectedRules.length === 0) {
      setError("质量监控至少需要关联一条规则");
      return;
    }
    const normalizedCompareDatasets = compareDatasets.map((dataset) => ({
      compareName: dataset.compareName.trim(),
      dimensionTableId: dataset.dimensionTableId,
      filterCondition: dataset.filterCondition?.trim() || null,
    }));
    const compareNames = new Set<string>();
    for (const dataset of normalizedCompareDatasets) {
      if (!dataset.compareName || dataset.compareName.length > 100) {
        setError("对比数据集名称不能为空且不能超过 100 个字符");
        return;
      }
      const key = dataset.compareName.toLowerCase();
      if (compareNames.has(key)) {
        setError(`对比数据集名称不能重复：${dataset.compareName}`);
        return;
      }
      compareNames.add(key);
      if (!dataset.dimensionTableId) {
        setError(`请选择对比数据集「${dataset.compareName}」对应的已发布模型`);
        return;
      }
    }
    const payload: DataQualityMonitorPayload = {
      monitorName: monitorName.trim(),
      description: description.trim() || null,
      dimensionTableId: table.dimensionTableId,
      whereClause: whereClause.trim() || null,
      owner: ownerName.trim() || null,
      expectedRevision: monitor?.revision,
      ruleIds: selectedRules.map((rule) => rule.id),
      compareDatasets: normalizedCompareDatasets,
      blockEnforcementEnabled,
      blockPolicy,
      alertPolicy,
      alertGroupId,
      workerGroup: workerGroup.trim() || "default",
    };
    setSaving(true);
    setError(undefined);
    try {
      if (monitor) {
        await updateQualityMonitor(monitor.id, payload);
        toast.success("质量监控已保存");
      } else {
        await createQualityMonitor(payload);
        toast.success("质量监控已创建");
      }
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      navigate("/data-quality/monitors", { replace: true });
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : "保存质量监控失败");
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="min-h-0 flex-1 space-y-4 overflow-y-auto">
      {error ? <Alert>{error}</Alert> : null}
      <BasicSection
        monitorName={monitorName}
        description={description}
        owner={ownerName}
        whereClause={whereClause}
        workerGroup={workerGroup}
        table={table}
        onChange={(patch) => {
          if (patch.monitorName !== undefined) setMonitorName(patch.monitorName);
          if (patch.description !== undefined) setDescription(patch.description);
          if (patch.owner !== undefined) setOwnerName(patch.owner);
          if (patch.whereClause !== undefined) setWhereClause(patch.whereClause);
          if (patch.workerGroup !== undefined) setWorkerGroup(patch.workerGroup);
          setError(undefined);
        }}
      />
      <RulesSection
        rules={selectedRules}
        onRemove={(ruleId) =>
          setSelectedRules((current) => current.filter((rule) => rule.id !== ruleId))
        }
        onNewRule={() => setNewRuleOpen(true)}
        onAddExisting={() => setAddExistingOpen(true)}
      />
      <CompareDatasetsSection
        datasets={compareDatasets}
        tables={compareTableOptions}
        loading={publishedTablesQuery.isPending}
        onChange={(next) => {
          setCompareDatasets(next);
          setError(undefined);
        }}
      />
      <PolicySection
        blockEnforcementEnabled={blockEnforcementEnabled}
        blockPolicy={blockPolicy}
        alertPolicy={alertPolicy}
        alertGroupId={alertGroupId}
        alertGroups={alertGroups}
        onChange={(patch) => {
          if (patch.blockEnforcementEnabled !== undefined) {
            setBlockEnforcementEnabled(patch.blockEnforcementEnabled);
          }
          if (patch.blockPolicy !== undefined) setBlockPolicy(patch.blockPolicy);
          if (patch.alertPolicy !== undefined) setAlertPolicy(patch.alertPolicy);
          if (patch.alertGroupId !== undefined) setAlertGroupId(patch.alertGroupId);
        }}
      />
      <div className="sticky bottom-0 flex items-center gap-2 border-t border-[var(--yak-components-panel-border)] bg-[var(--yak-components-panel-bg)] py-3">
        <Button
          size="sm"
          variant="primary"
          isPending={saving}
          isDisabled={saving}
          onClick={() => void save()}
        >
          保存
        </Button>
        <Button
          size="sm"
          variant="secondary"
          isDisabled={saving}
          onClick={() => navigate(backPath)}
        >
          取消
        </Button>
      </div>
      {newRuleOpen ? (
        <RuleEditorModal
          open
          mode="create"
          dimensionTableId={table.dimensionTableId}
          onClose={() => setNewRuleOpen(false)}
          onSaved={(savedRule) => {
            setSelectedRules((current) =>
              current.some((rule) => rule.id === savedRule.id) ? current : [...current, savedRule],
            );
            setNewRuleOpen(false);
          }}
        />
      ) : null}
      {addExistingOpen ? (
        <AddRulesModal
          open
          dimensionTableId={table.dimensionTableId}
          selectedIds={selectedRules.map((rule) => rule.id)}
          onClose={() => setAddExistingOpen(false)}
          onConfirm={(rules) => {
            setSelectedRules((current) => {
              const existing = new Set(current.map((rule) => rule.id));
              return [...current, ...rules.filter((rule) => !existing.has(rule.id))];
            });
            setAddExistingOpen(false);
          }}
        />
      ) : null}
    </div>
  );
}
