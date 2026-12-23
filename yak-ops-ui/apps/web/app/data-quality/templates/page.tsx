import { useQuery } from "@tanstack/react-query";
import { Badge, Button, Table, type TableColumns } from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useMemo, useState } from "react";
import { Link } from "react-router-dom";

import { listQualityRuleTemplates, type DataQualityRuleTemplate } from "@/service/data-quality";
import { QualityPageShell } from "../components/quality-page-shell";
import { QualityLoadError } from "../components/quality-page-state";
import { ThresholdSummary } from "../components/threshold-summary";
import { QUALITY_DIMENSION_LABELS, RULE_SCOPE_LABELS } from "../presentation";
import { qualityKeys, useQualityScope } from "../query-keys";

export function DataQualityTemplatesPage() {
  const scope = useQualityScope();
  const [category, setCategory] = useState<string>("ALL");
  const query = useQuery({
    queryKey: qualityKeys.ruleTemplates(scope),
    queryFn: ({ signal }) => listQualityRuleTemplates(signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const templates = useMemo(() => query.data ?? [], [query.data]);
  const categories = useMemo(() => {
    const values: string[] = [];
    for (const template of templates) {
      if (!values.includes(template.category)) values.push(template.category);
    }
    return values;
  }, [templates]);
  const filtered =
    category === "ALL" ? templates : templates.filter((item) => item.category === category);

  const columns: TableColumns<DataQualityRuleTemplate> = [
    { key: "name", title: "模板名称", dataIndex: "name", minWidth: 180, ellipsis: true },
    {
      key: "category",
      title: "类别",
      dataIndex: "category",
      width: 110,
    },
    {
      key: "dimension",
      title: "质量维度",
      width: 110,
      render: (_value, record) =>
        record.qualityDimensionLabel ??
        QUALITY_DIMENSION_LABELS[record.qualityDimension] ??
        record.qualityDimension,
    },
    {
      key: "scope",
      title: "关联范围",
      width: 90,
      render: (_value, record) => RULE_SCOPE_LABELS[record.ruleScope],
    },
    {
      key: "thresholds",
      title: "默认阈值",
      minWidth: 200,
      render: (_value, record) => (
        <ThresholdSummary templateName={record.name} thresholds={record.defaultThresholds} />
      ),
    },
    {
      key: "description",
      title: "模板描述",
      dataIndex: "description",
      minWidth: 260,
      ellipsis: true,
    },
    {
      key: "actions",
      title: "操作",
      width: 150,
      render: (_value, record) =>
        record.ruleScope === "TABLE" ? (
          <Link
            to={`/data-quality/rules/batch?templateCode=${encodeURIComponent(record.code)}`}
            className="inline-flex h-7 items-center rounded px-2 text-xs text-[var(--yak-color-primary)] hover:bg-[var(--yak-color-hover)]"
          >
            批量配置规则
          </Link>
        ) : (
          <span
            className="inline-flex h-7 items-center px-2 text-xs text-[var(--yak-components-muted-text)]"
            title="字段级模板暂不支持批量配置"
          >
            字段级暂不支持
          </span>
        ),
    },
  ];

  return (
    <QualityPageShell
      title="规则模板库"
      extra={
        <Button
          size="sm"
          variant="secondary"
          isDisabled={query.isFetching}
          onClick={() => void query.refetch()}
        >
          <RefreshCw size={14} className={query.isFetching ? "animate-spin" : undefined} />
          刷新
        </Button>
      }
    >
      {query.isError ? (
        <QualityLoadError
          message={query.error instanceof Error ? query.error.message : "规则模板加载失败"}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <>
          <div className="flex shrink-0 flex-wrap items-center gap-1.5">
            <Button
              size="sm"
              variant={category === "ALL" ? "primary" : "secondary"}
              onClick={() => setCategory("ALL")}
            >
              全部（{templates.length}）
            </Button>
            {categories.map((item) => (
              <Button
                key={item}
                size="sm"
                variant={category === item ? "primary" : "secondary"}
                onClick={() => setCategory(item)}
              >
                {item}（{templates.filter((template) => template.category === item).length}）
              </Button>
            ))}
          </div>
          <div className="mt-3 min-h-0 flex-1 overflow-auto">
            <Table<DataQualityRuleTemplate>
              columns={columns}
              dataSource={filtered}
              rowKey="code"
              size="small"
              loading={query.isPending}
              pagination={false}
              emptyText="暂无规则模板"
            />
          </div>
          <div className="pt-2 text-xs text-[var(--yak-components-muted-text)]">
            <Badge tone="info">基础模板</Badge>
            <span className="ml-2">当前版本提供基础系统模板，更多模板将在后续迭代扩充。</span>
          </div>
        </>
      )}
    </QualityPageShell>
  );
}
