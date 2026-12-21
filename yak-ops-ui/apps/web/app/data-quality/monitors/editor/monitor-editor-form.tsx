import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Button, toast } from "@yak-ops/yak-ui";
import { useState } from "react";
import { useNavigate } from "react-router-dom";

import {
  createQualityMonitor,
  listQualityTemplates,
  updateQualityMonitor,
  type DataQualityTable,
  type DataQualityTableField,
} from "@/service/data-quality";
import { QualityPageShell } from "../../components/quality-page-shell";
import { qualityKeys, useQualityScope } from "../../query-keys";
import {
  buildMonitorPayload,
  isColumnRule,
  validateMonitorDraft,
  type MonitorDraft,
} from "./model";
import { MonitorBasicSection } from "./components/basic-section";
import { MonitorRulesSection } from "./components/rules-section";
import { MonitorSettingsSection } from "./components/settings-section";

export function MonitorEditorForm({
  initialDraft,
  monitorId,
  expectedRevision,
  tables,
  fields,
  selectedTable,
  tableLoading,
  tableError,
  onRetryTable,
  onTableSelected,
}: {
  initialDraft: MonitorDraft;
  monitorId?: number;
  expectedRevision?: number;
  tables: DataQualityTable[];
  fields: DataQualityTableField[];
  selectedTable?: DataQualityTable;
  tableLoading: boolean;
  tableError: boolean;
  onRetryTable: () => void;
  onTableSelected: (dimensionTableId: string) => void;
}) {
  const navigate = useNavigate();
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState(initialDraft);
  const [formError, setFormError] = useState<string>();
  const templatesQuery = useQuery({
    queryKey: [...qualityKeys.templates(scope), "enabled-options"],
    queryFn: ({ signal }) => listQualityTemplates({ enabled: true }, signal),
    enabled: Boolean(scope),
    staleTime: 30_000,
  });
  const templates = templatesQuery.data ?? [];

  const mutation = useMutation({
    mutationFn: () => {
      const payload = buildMonitorPayload(draft, expectedRevision);
      return monitorId ? updateQualityMonitor(monitorId, payload) : createQualityMonitor(payload);
    },
    onSuccess: async (monitor) => {
      toast.success(monitorId ? "监控配置已保存" : "监控已创建");
      await queryClient.invalidateQueries({ queryKey: qualityKeys.all(scope) });
      navigate(`/data-quality/monitors/${monitor.id}`, { replace: true });
    },
    onError: (error) => {
      setFormError(error.message || "保存监控失败");
      toast.error(error.message || "保存监控失败");
    },
  });

  const update = (patch: Partial<MonitorDraft>) => {
    setDraft((current) => ({ ...current, ...patch }));
    setFormError(undefined);
  };

  const handleTableChange = (dimensionTableId: string) => {
    onTableSelected(dimensionTableId);
    setDraft((current) => ({
      ...current,
      dimensionTableId,
      rules: current.rules.map((rule) =>
        isColumnRule(rule.ruleType) || rule.ruleType === "CUSTOM_SQL"
          ? { ...rule, columnName: "" }
          : rule,
      ),
    }));
    setFormError(undefined);
  };

  const submit = () => {
    if (draft.dimensionTableId && tableLoading) {
      setFormError("正在加载模型表元数据，请稍候");
      return;
    }
    if (draft.dimensionTableId && tableError) {
      setFormError("模型表元数据加载失败，请重试");
      return;
    }
    if (draft.rules.some((rule) => rule.templateId) && templatesQuery.isPending) {
      setFormError("规则模板列表正在加载，请稍候");
      return;
    }
    if (draft.rules.some((rule) => rule.templateId) && templatesQuery.isError) {
      setFormError("规则模板列表加载失败，请重试后再保存");
      return;
    }
    if (
      templatesQuery.isSuccess &&
      draft.rules.some(
        (rule) => rule.templateId && !templates.some((template) => template.id === rule.templateId),
      )
    ) {
      setFormError("部分规则引用的模板已停用或删除，请重新选择规则模板");
      return;
    }
    const fieldNames = new Set(fields.map((field) => field.fieldName));
    const validationError = validateMonitorDraft(draft, fieldNames);
    if (validationError) {
      setFormError(validationError);
      return;
    }
    setFormError(undefined);
    mutation.mutate();
  };

  return (
    <QualityPageShell
      title={monitorId ? "编辑质量监控" : "新建质量监控"}
      extra={
        <div className="flex items-center gap-2">
          <Button
            size="sm"
            variant="secondary"
            isDisabled={mutation.isPending}
            onClick={() =>
              navigate(monitorId ? `/data-quality/monitors/${monitorId}` : "/data-quality/monitors")
            }
          >
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            isPending={mutation.isPending}
            isDisabled={mutation.isPending}
            onClick={submit}
          >
            保存
          </Button>
        </div>
      }
    >
      <div className="min-h-0 flex-1 space-y-4 overflow-y-auto">
        {formError ? <Alert>{formError}</Alert> : null}
        {templatesQuery.isError ? (
          <Alert className="flex flex-wrap items-center justify-between gap-3">
            <span>规则模板加载失败，自定义模板暂不可选。</span>
            <Button size="sm" variant="secondary" onClick={() => void templatesQuery.refetch()}>
              重试
            </Button>
          </Alert>
        ) : null}
        <MonitorBasicSection
          draft={draft}
          tables={tables}
          selectedTable={selectedTable}
          tableLoading={tableLoading}
          tableError={tableError}
          onRetryTable={onRetryTable}
          disabled={mutation.isPending}
          onChange={update}
          onTableChange={handleTableChange}
        />
        <MonitorRulesSection
          rules={draft.rules}
          fields={fields}
          templates={templates}
          templatesLoading={templatesQuery.isPending}
          templatesError={templatesQuery.isError}
          disabled={mutation.isPending}
          onChange={(rules) => update({ rules })}
        />
        <MonitorSettingsSection draft={draft} disabled={mutation.isPending} onChange={update} />
      </div>
    </QualityPageShell>
  );
}
