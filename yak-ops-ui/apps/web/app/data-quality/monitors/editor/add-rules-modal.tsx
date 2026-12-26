import { useQuery } from "@tanstack/react-query";
import { Badge, Input, Modal, Table, type TableColumns } from "@yak-ops/yak-ui";
import { useMemo, useState } from "react";

import { listQualityRules, type DataQualityRule } from "@/service/data-quality";
import { ThresholdSummary } from "../../components/threshold-summary";
import { RULE_SCOPE_LABELS, SEVERITY_LABELS, severityTone } from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";

export function AddRulesModal({
  open,
  dimensionTableId,
  selectedIds,
  onClose,
  onConfirm,
}: {
  open: boolean;
  dimensionTableId: string;
  selectedIds: number[];
  onClose: () => void;
  onConfirm: (rules: DataQualityRule[]) => void;
}) {
  const scope = useQualityScope();
  const [keyword, setKeyword] = useState("");
  const [selectedKeys, setSelectedKeys] = useState<Array<string | number | bigint>>([]);
  const query = useQuery({
    queryKey: [...qualityKeys.rules(scope), "candidates", dimensionTableId],
    queryFn: ({ signal }) =>
      listQualityRules({ pageNo: 1, pageSize: 100, dimensionTableId }, signal),
    enabled: open && Boolean(scope && dimensionTableId),
  });
  const candidates = useMemo(() => {
    const selected = new Set(selectedIds);
    const normalized = keyword.trim().toLowerCase();
    return (query.data?.totalList ?? []).filter(
      (rule) =>
        !selected.has(rule.id) && (!normalized || rule.ruleName.toLowerCase().includes(normalized)),
    );
  }, [keyword, query.data, selectedIds]);

  const columns: TableColumns<DataQualityRule> = [
    {
      key: "ruleName",
      title: "ID / 规则名称",
      minWidth: 200,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="text-xs text-[var(--yak-components-muted-text)]">{record.id}</div>
          <div className="truncate text-[13px] font-medium">{record.ruleName}</div>
        </div>
      ),
    },
    {
      key: "severity",
      title: "重要程度",
      width: 90,
      render: (_value, record) => (
        <Badge tone={severityTone(record.severity)}>{SEVERITY_LABELS[record.severity]}</Badge>
      ),
    },
    {
      key: "scope",
      title: "关联范围",
      width: 90,
      render: (_value, record) => (
        <div className="text-xs">
          <div>{RULE_SCOPE_LABELS[record.ruleScope]}</div>
          {record.fieldName ? (
            <div className="text-[var(--yak-components-muted-text)]">{record.fieldName}</div>
          ) : null}
        </div>
      ),
    },
    {
      key: "templateName",
      title: "规则模板",
      dataIndex: "templateName",
      width: 150,
      ellipsis: true,
    },
    {
      key: "threshold",
      title: "监控阈值",
      minWidth: 170,
      render: (_value, record) => (
        <ThresholdSummary
          templateName={record.templateName}
          summary={record.thresholdSummary}
          thresholds={record.thresholds}
        />
      ),
    },
  ];

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="批量添加规则"
      width={900}
      footer={
        <div className="flex items-center justify-between gap-2">
          <span className="text-xs text-[var(--yak-components-muted-text)]">
            已选 {selectedKeys.length} 条规则
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              className="inline-flex h-7 items-center rounded border border-[var(--yak-components-control-border)] px-3 text-xs hover:bg-[var(--yak-color-hover)]"
              onClick={onClose}
            >
              取消
            </button>
            <button
              type="button"
              className="inline-flex h-7 items-center rounded bg-[var(--yak-color-primary)] px-3 text-xs text-white disabled:opacity-50"
              disabled={selectedKeys.length === 0}
              onClick={() => {
                const ids = new Set(selectedKeys.map(Number));
                onConfirm(candidates.filter((rule) => ids.has(rule.id)));
                setSelectedKeys([]);
                setKeyword("");
                onClose();
              }}
            >
              确认
            </button>
          </div>
        </div>
      }
    >
      <div className="space-y-3">
        <div className="w-[240px]">
          <Input
            size="small"
            variant="outlined"
            value={keyword}
            placeholder="搜索规则名称"
            onChange={(event) => setKeyword(event.target.value)}
          />
        </div>
        <div className="max-h-[52vh] overflow-auto">
          <Table<DataQualityRule>
            columns={columns}
            dataSource={candidates}
            rowKey="id"
            size="small"
            loading={query.isPending}
            pagination={false}
            rowSelection={{
              selectedRowKeys: selectedKeys,
              onChange: (keys) => setSelectedKeys(keys),
            }}
            emptyText={query.isError ? "规则加载失败" : "暂无可添加规则，请更改筛选条件或新建规则"}
          />
        </div>
      </div>
    </Modal>
  );
}
