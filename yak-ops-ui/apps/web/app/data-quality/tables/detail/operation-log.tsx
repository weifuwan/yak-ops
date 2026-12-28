import { useQuery } from "@tanstack/react-query";
import {
  Drawer,
  DrawerClose,
  DrawerContent,
  DrawerDescription,
  DrawerTitle,
  Table,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { X } from "lucide-react";
import { useState } from "react";
import { listAuditLogs, type AuditRecord } from "@/service/audit";
import { QualityLoadError } from "../../components/quality-page-state";
import { formatDateTime } from "../../presentation";
import { qualityKeys, useQualityScope } from "../../query-keys";

const columns: TableColumns<AuditRecord> = [
  {
    key: "date",
    title: "操作时间",
    width: 172,
    render: (_, row) => formatDateTime(row.createTime),
  },
  { key: "user", title: "操作人", dataIndex: "userName", width: 105, ellipsis: true },
  { key: "action", title: "操作", dataIndex: "operation", width: 100 },
  { key: "object", title: "对象名称", dataIndex: "modelName", minWidth: 160, ellipsis: true },
];
export function OperationLog({ name, onClose }: { name: string; onClose: () => void }) {
  const scope = useQualityScope();
  const [pageNo, setPage] = useState(1);
  const params = { modelTypes: "DataQuality", modelName: name, pageNo, pageSize: 20 };
  const query = useQuery({
    queryKey: [...qualityKeys.all(scope), "audit", params],
    queryFn: ({ signal }) => listAuditLogs(params, signal),
  });
  return (
    <Drawer
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
    >
      <DrawerContent width={700} className="p-5">
        <div className="flex items-center justify-between">
          <DrawerTitle className="text-sm font-semibold">操作日志</DrawerTitle>
          <DrawerClose aria-label="关闭操作日志" className="cursor-pointer p-1">
            <X size={16} />
          </DrawerClose>
        </div>
        <DrawerDescription className="my-3 break-words text-xs text-[var(--yak-components-muted-text)]">
          数据质量 · 对象名称包含「{name}」
        </DrawerDescription>
        <div className="min-h-0 overflow-auto">
          {query.isError ? (
            <QualityLoadError message={query.error.message} onRetry={() => void query.refetch()} />
          ) : (
            <Table<AuditRecord & { key: number }>
              columns={columns}
              dataSource={query.data?.totalList.map((row, key) => ({ ...row, key })) ?? []}
              rowKey="key"
              size="small"
              scroll={{ x: true }}
              className="@container"
              emptyClassName="sticky left-0 w-[100cqw]"
              loading={query.isPending}
              emptyText="暂无操作记录"
              pagination={{
                current: pageNo,
                pageSize: params.pageSize,
                total: query.data?.total ?? 0,
                onChange: setPage,
              }}
            />
          )}
        </div>
      </DrawerContent>
    </Drawer>
  );
}
