import { useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "@yak-ops/yak-ui";
import { useMemo, useState, useRef, useEffect } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";

import {
  createQualityMonitor,
  listAllQualityTables,
  updateQualityMonitor,
  updateQualityMonitorTags,
  type DataQualityTag,
  type DataQualityMonitor,
  type DataQualityMonitorCompareDataset,
  type DataQualityMonitorPayload,
  type DataQualityRule,
  type DataQualityTable,
} from "@/service/data-quality";
import { useAuth } from "@/hooks/use-auth";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { DEFAULT_ALERT_POLICY, DEFAULT_BLOCK_POLICY } from "../../presentation";
import { AddRulesModal } from "./add-rules-modal";
import { RuleEditorModal } from "../../rules/rule-editor-body";
import { CompareDatasetsSection, RulesSection } from "./form-sections";
import { BasicSection } from "./basic-config";
import { PolicySection, RunSettings } from "./runtime-settings";
import { EditorLayout, useSectionNavigation, type SectionKey } from "./editor-layout";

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
  const { currentUser } = useAuth();
  const navigation = useSectionNavigation();
  const [revision] = useState(monitor?.revision);
  const [originalTags] = useState(() => new Set(monitor?.tags?.map((t) => t.id)));
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  const [workflow, setWorkflow] = useState(false);
  const [tags, setTags] = useState<DataQualityTag[]>(monitor?.tags ?? []);
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [monitorName, setMonitorName] = useState(
    monitor?.monitorName ?? `${table.dimensionTableName ?? table.dimensionTableId}_质量监控`,
  );
  const [description, setDescription] = useState(monitor?.description ?? "");
  const [ownerName, setOwnerName] = useState(monitor?.ownerName || currentUser?.userName || "");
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
  const [search] = useSearchParams();
  const fromRules = search.get("from") === "rules";
  const fromTable = fromRules || search.get("from") === "table";
  const tablePath = "/data-quality/tables/" + encodeURIComponent(table.dimensionTableId);
  const backPath =
    monitor && !fromTable
      ? "/data-quality/monitors"
      : fromRules && monitor
        ? tablePath + "?tab=rules&monitorId=" + monitor.id
        : tablePath + "?tab=monitors";

  function invalid(section: SectionKey, message: string) {
    setError(message);
    navigation.locate(section);
  }
  const save = async () => {
    if (!monitorName.trim() || monitorName.trim().length > 100)
      return invalid("basic-config", "请填写 100 个字符以内的质量监控名称");
    if (!ownerName.trim()) return invalid("basic-config", "请选择质量监控负责人");
    if (!selectedRules.length) return invalid("quality-rules", "质量监控至少需要关联一条规则");
    const names = new Set(compareDatasets.map((item) => item.compareName.toLowerCase()));
    for (const rule of selectedRules) {
      const dataset = rule.params?.compareDatasetName;
      if (typeof dataset === "string" && !names.has(dataset.trim().toLowerCase())) {
        return invalid(
          "compare-datasets",
          `请添加规则「${rule.ruleName}」引用的对比数据集「${dataset}」`,
        );
      }
    }
    const payload: DataQualityMonitorPayload = {
      monitorName: monitorName.trim(),
      description: description.trim() || null,
      dimensionTableId: table.dimensionTableId,
      whereClause: whereClause.trim() || null,
      owner: ownerName.trim() || null,
      expectedRevision: revision,
      ruleIds: selectedRules.map((rule) => rule.id),
      compareDatasets,
      tenantCode: monitor?.tenantCode ?? undefined,
      blockEnforcementEnabled,
      blockPolicy,
      alertPolicy,
      alertGroupId,
      workerGroup: workerGroup.trim() || "default",
    };
    setSaving(true);
    setError(undefined);
    try {
      const saved = monitor
        ? await updateQualityMonitor(monitor.id, payload)
        : await createQualityMonitor(payload);
      if (!mounted.current) {
        void queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
        return;
      }
      const selected = new Set(tags.map((t) => t.id));
      const addTagIds = [...selected].filter((id) => !originalTags.has(id));
      const removeTagIds = [...originalTags].filter((id) => !selected.has(id));
      let tagsFailed = false;
      if (addTagIds.length || removeTagIds.length) {
        try {
          await updateQualityMonitorTags({ ids: [saved.id], addTagIds, removeTagIds });
        } catch {
          tagsFailed = true;
        }
      }
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      if (!mounted.current) return;
      if (tagsFailed) {
        toast.error("监控已保存，标签更新失败。请在质量监控列表中重新编辑标签。");
      } else {
        toast.success(monitor ? "质量监控已保存" : "质量监控已创建");
      }
      navigate(
        workflow && !tagsFailed
          ? "/data-development"
          : fromTable
            ? backPath
            : "/data-quality/monitors",
        {
          replace: true,
        },
      );
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : "保存质量监控失败");
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <EditorLayout
        navigation={navigation}
        editing={!!monitor}
        fromTable={fromTable}
        backPath={backPath}
        saving={saving}
        onSave={() => void save()}
        onCancel={() => navigate(backPath)}
        error={error}
      >
        {{
          "basic-config": (
            <BasicSection
              monitorName={monitorName}
              owner={ownerName}
              description={description}
              table={table}
              whereClause={whereClause}
              tags={tags}
              onTagsChange={setTags}
              onChange={(patch) => {
                if (patch.monitorName !== undefined) setMonitorName(patch.monitorName);
                if (patch.owner !== undefined) setOwnerName(patch.owner);
                if (patch.whereClause !== undefined) setWhereClause(patch.whereClause);
                if (patch.description !== undefined) setDescription(patch.description);
                setError(undefined);
              }}
            />
          ),
          "compare-datasets": (
            <CompareDatasetsSection
              datasets={compareDatasets}
              tables={compareTableOptions}
              loading={publishedTablesQuery.isPending}
              failed={publishedTablesQuery.isError}
              onRetry={() => void publishedTablesQuery.refetch()}
              onChange={(next) => {
                setCompareDatasets(next);
                setError(undefined);
              }}
            />
          ),
          "quality-rules": (
            <RulesSection
              rules={selectedRules}
              onRemove={(ids) =>
                setSelectedRules((current) => current.filter((r) => !ids.includes(r.id)))
              }
              onNewRule={() => setNewRuleOpen(true)}
              onAddExisting={() => setAddExistingOpen(true)}
            />
          ),
          "schedule-settings": (
            <RunSettings
              workerGroup={workerGroup}
              onGroupChange={setWorkerGroup}
              workflow={workflow}
              onWorkflowChange={setWorkflow}
            />
          ),
          "notification-settings": (
            <PolicySection
              blockEnforcementEnabled={blockEnforcementEnabled}
              blockPolicy={blockPolicy}
              alertPolicy={alertPolicy}
              alertGroupId={alertGroupId}
              onChange={(patch) => {
                if (patch.blockEnforcementEnabled !== undefined)
                  setBlockEnforcementEnabled(patch.blockEnforcementEnabled);
                if (patch.blockPolicy !== undefined) setBlockPolicy(patch.blockPolicy);
                if (patch.alertPolicy !== undefined) setAlertPolicy(patch.alertPolicy);
                if (patch.alertGroupId !== undefined) setAlertGroupId(patch.alertGroupId);
                setError(undefined);
              }}
            />
          ),
        }}
      </EditorLayout>
      {newRuleOpen ? (
        <RuleEditorModal
          open
          mode="create"
          dimensionTableId={table.dimensionTableId}
          onClose={() => setNewRuleOpen(false)}
          onSaved={(savedRule) => {
            setError(undefined);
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
            setError(undefined);
            setSelectedRules((current) => {
              const existing = new Set(current.map((rule) => rule.id));
              return [...current, ...rules.filter((rule) => !existing.has(rule.id))];
            });
            setAddExistingOpen(false);
          }}
        />
      ) : null}
    </>
  );
}
