import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Table, type TableColumns } from "@yak-ops/yak-ui";
import { TriangleAlert } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";
import {
  deleteQualityRule,
  getQualityExecution,
  getQualityMonitor,
  type DataQualityRule,
} from "@/service/data-quality";
import { ConfirmModal } from "../../components/confirm-modal";
import { RunMonitorModal } from "../../components/run-monitor-modal";
import { EXECUTION_STATUS_LABELS, resultLabel } from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";
import { RuleEditorModal } from "../rule-editor-body";
import type { Target } from "./generate-rules";
import { tableName } from "./table-picker";

export type Generation = Target & { rule?: DataQualityRule; skipped?: boolean; error?: string };
const action =
  "cursor-pointer whitespace-nowrap text-[var(--yak-color-primary)] hover:underline disabled:cursor-default disabled:text-[var(--yak-components-muted-text)]";

function RunStatus({ executionNo, ruleId }: { executionNo: string; ruleId: number }) {
  const scope = useQualityScope();
  const query = useQuery({
    queryKey: qualityKeys.execution(scope, executionNo),
    queryFn: ({ signal }) => getQualityExecution(executionNo, signal),
    refetchInterval: (q) =>
      q.state.data?.executionStatus === "WAITING" || q.state.data?.executionStatus === "RUNNING"
        ? 3000
        : false,
  });
  const execution = query.data;
  const result = execution?.rules?.find((item) => item.ruleId === ruleId);
  return (
    <Link
      target="_blank"
      rel="noreferrer"
      className={action}
      to={`/data-quality/executions/${encodeURIComponent(executionNo)}?ruleId=${ruleId}`}
    >
      {query.isError
        ? "查看记录"
        : result
          ? resultLabel(result.checkResult)
          : execution
            ? EXECUTION_STATUS_LABELS[execution.executionStatus]
            : "查询中…"}
    </Link>
  );
}

function RunAction({
  rule,
  monitorId,
  onStarted,
}: {
  rule: DataQualityRule;
  monitorId: number;
  onStarted: (executionNo: string) => void;
}) {
  const scope = useQualityScope();
  const [open, setOpen] = useState(false);
  const query = useQuery({
    queryKey: qualityKeys.monitor(scope, monitorId),
    queryFn: ({ signal }) => getQualityMonitor(monitorId, signal),
    enabled: open,
  });
  return (
    <>
      <button
        type="button"
        className={action}
        disabled={!rule.enabled || open}
        onClick={() => setOpen(true)}
      >
        {open && query.isFetching ? "加载中…" : "测试运行"}
      </button>
      {open &&
        !query.isFetching &&
        (query.isError || !query.data?.rules?.some((r) => r.id === rule.id && r.enabled) ? (
          <button
            type="button"
            className="text-[var(--yak-components-danger-text)]"
            onClick={() => setOpen(false)}
          >
            {query.isError ? "加载失败，关闭" : "规则已停用或未关联，关闭"}
          </button>
        ) : (
          <RunMonitorModal
            monitor={query.data}
            onClose={() => setOpen(false)}
            onStarted={onStarted}
          />
        ))}
    </>
  );
}

export function Verification({
  results,
  onRetry,
  onFinish,
}: {
  results: Generation[];
  onRetry: () => void;
  onFinish: () => void;
}) {
  const scope = useQualityScope();
  const client = useQueryClient();
  const [rows, setRows] = useState(results);
  const [runs, setRuns] = useState<Record<number, string>>({});
  const [edit, setEdit] = useState<DataQualityRule>();
  const [remove, setRemove] = useState<DataQualityRule>();
  const created = rows.filter((r) => r.rule);
  const unlinked = created.filter((r) => !r.monitor).length;
  const notRun = created.filter((r) => r.rule && !runs[r.rule.id]).length;
  const columns: TableColumns<Generation> = [
    {
      key: "rule",
      title: "规则名称",
      minWidth: 215,
      render: (_, r) =>
        r.rule ? (
          <button
            className={action + " max-w-full truncate"}
            title={r.rule.ruleName}
            onClick={() => setEdit(r.rule)}
          >
            {r.rule.ruleName}
          </button>
        ) : r.skipped ? (
          "已存在同模板规则"
        ) : (
          <div className="whitespace-normal break-all text-[var(--yak-components-danger-text)]">
            {r.error}
          </div>
        ),
    },
    {
      key: "status",
      title: "生成状态",
      width: 98,
      render: (_, r) =>
        r.rule ? (
          <span className="text-[var(--yak-color-success)]">成功</span>
        ) : r.skipped ? (
          "已跳过"
        ) : (
          <span className="text-[var(--yak-components-danger-text)]">提交失败</span>
        ),
    },
    {
      key: "table",
      title: "表名",
      minWidth: 145,
      render: (_, r) => (
        <Link
          target="_blank"
          rel="noreferrer"
          className={action}
          to={`/data-quality/tables/${encodeURIComponent(r.table.dimensionTableId)}`}
        >
          {tableName(r.table)}
          {r.field && `.${r.field}`}
        </Link>
      ),
    },
    {
      key: "monitor",
      title: "质量监控",
      minWidth: 165,
      render: (_, r) =>
        !r.rule ? (
          "—"
        ) : r.monitor ? (
          <Link
            className={action}
            target="_blank"
            rel="noreferrer"
            to={`/data-quality/monitors/${r.monitor.id}/edit`}
          >
            {r.monitor.monitorName}
          </Link>
        ) : (
          <Link
            className={action}
            target="_blank"
            rel="noreferrer"
            to={`/data-quality/monitors/new?dimensionTableId=${encodeURIComponent(r.rule.dimensionTableId)}&ruleId=${r.rule.id}`}
          >
            新建质量监控
          </Link>
        ),
    },
    {
      key: "owner",
      title: "负责人",
      width: 110,
      render: (_, r) => r.rule?.ownerName || r.table.tableOwner || "—",
    },
    {
      key: "run",
      title: "运行状态",
      width: 108,
      render: (_, r) =>
        !r.rule ? (
          "—"
        ) : runs[r.rule.id] ? (
          <RunStatus executionNo={runs[r.rule.id]} ruleId={r.rule.id} />
        ) : !r.rule.enabled ? (
          "未启用"
        ) : (
          "未运行"
        ),
    },
    {
      key: "actions",
      title: "操作",
      fixed: "right",
      width: 260,
      render: (_, r) => {
        const rule = r.rule;
        if (!rule) return "—";
        return (
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            {r.monitor && (
              <RunAction
                monitorId={r.monitor.id}
                rule={rule}
                onStarted={(executionNo) =>
                  setRuns((prev) => ({ ...prev, [rule.id]: executionNo }))
                }
              />
            )}
            <button type="button" className={action} onClick={() => setEdit(rule)}>
              规则详情
            </button>
            {r.monitor && (
              <Link
                className={action}
                target="_blank"
                rel="noreferrer"
                to={`/data-quality/monitors/${r.monitor.id}/edit`}
              >
                订阅管理
              </Link>
            )}
            <button type="button" className={action} onClick={() => setRemove(rule)}>
              删除
            </button>
          </div>
        );
      },
    },
  ];
  return (
    <>
      <div className="min-h-0 flex-1 overflow-auto px-[4.1667%] py-6">
        <h2 className="text-base font-semibold">规则验证</h2>
        <p className="mt-1 mb-4 text-[var(--yak-components-muted-text)]">
          已创建 {results.filter((r) => r.rule).length} 条，跳过{" "}
          {results.filter((r) => r.skipped).length} 条，提交失败{" "}
          {results.filter((r) => r.error).length} 条。
        </p>
        {unlinked > 0 && (
          <div className="mb-2 flex items-center gap-2 bg-amber-500/10 px-3 py-2">
            <TriangleAlert size={15} className="text-amber-500" />
            {unlinked} 条新规则生成时未关联监控。请新建监控，或到质量监控中添加已有规则。
          </div>
        )}
        {notRun > 0 && (
          <div className="mb-4 flex items-center gap-2 bg-amber-500/10 px-3 py-2">
            <TriangleAlert size={15} className="text-amber-500" />
            还有 {notRun} 条规则未在此页发起试跑。测试运行会执行所选监控下所有启用的规则，需要可用的
            Doris 环境。
          </div>
        )}
        <Table
          columns={columns}
          dataSource={rows}
          size="small"
          rowKey={(r) => r.table.dimensionTableId}
          pagination={false}
          emptyText="本次创建的规则已删除"
        />
      </div>
      <footer className="flex shrink-0 items-center gap-3 border-t border-[var(--yak-components-panel-border)] px-6 py-3.5">
        <Button size="sm" variant="primary" onClick={onFinish}>
          完成验证
        </Button>
        {results.some((r) => r.error) && (
          <Button size="sm" variant="secondary" onClick={onRetry}>
            重新配置失败项
          </Button>
        )}
        <span className="text-[var(--yak-components-muted-text)]">
          已创建的规则自动保存，完成验证后返回模板列表。
        </span>
      </footer>
      {edit && (
        <RuleEditorModal
          open
          mode="edit"
          rule={edit}
          dimensionTableId={edit.dimensionTableId}
          onClose={() => setEdit(undefined)}
          onSaved={(rule) => {
            setRows((items) =>
              items.map((item) =>
                item.rule?.id === rule.id
                  ? { ...item, rule, field: rule.fieldName ?? undefined }
                  : item,
              ),
            );
            setRuns((previous) => {
              const next = { ...previous };
              delete next[rule.id];
              return next;
            });
            setEdit(undefined);
          }}
        />
      )}
      {remove && (
        <ConfirmModal
          open
          title="删除规则"
          danger
          confirmLabel="删除"
          message={`确定删除规则“${remove.ruleName}”及其监控关联吗？`}
          onClose={() => setRemove(undefined)}
          onConfirm={async () => {
            await deleteQualityRule(remove.id);
            setRows((items) => items.filter((item) => item.rule?.id !== remove.id));
            void client.invalidateQueries({ queryKey: qualityKeys.all(scope) });
          }}
        />
      )}
    </>
  );
}
