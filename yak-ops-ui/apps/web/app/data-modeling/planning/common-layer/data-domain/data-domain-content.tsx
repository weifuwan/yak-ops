import { SpaceAdmin } from "@/app/data-modeling/components/space-admin";
import { useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { LoaderCircle, Plus } from "lucide-react";
import { Button, Modal, toast } from "@yak-ops/yak-ui";

import { dataDomainApi } from "@/service/data-modeling/planning/common-layer/data-domain";
import { planningQueryKeys } from "../../query-keys";
import DataDomainCard from "./data-domain-card";
import DataDomainDetail from "./data-domain-detail";
import DataDomainFormDialog from "./data-domain-form-dialog";
import type { DataDomainRecord } from "../types";
import { isSystemRecord } from "../types";
import type { DataDomainFormValues } from "./types";

interface Props { projectCode: string; }

function CreateDomainCard({ onClick }: { onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex min-h-[182px] cursor-pointer flex-col items-center justify-center gap-2 border border-dashed border-[#c8d0e5] bg-white text-[#9ca1ba] transition-colors hover:border-[var(--yak-color-primary)] hover:bg-[#fafbff] hover:text-[var(--yak-color-primary)]"
      style={{ borderRadius: 6 }}
    >
      <Plus size={20} strokeWidth={1.5} />
      <span className="text-xs">新建域</span>
    </button>
  );
}

export function DataModelingDataDomainPage({ projectCode }: Props) {
  const queryClient = useQueryClient();
  const [selectedId, setSelectedId] = useState("");
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<DataDomainRecord>();
  const [saving, setSaving] = useState(false);
  const [openingId, setOpeningId] = useState("");
  const [pendingDelete, setPendingDelete] = useState<DataDomainRecord>();
  const [deleting, setDeleting] = useState(false);

  const listQueryKey = planningQueryKeys.dataDomainAll(projectCode);
  const listQuery = useQuery({
    queryKey: listQueryKey,
    queryFn: () => dataDomainApi.all<DataDomainRecord>(projectCode),
    enabled: Boolean(projectCode),
  });
  const detailQuery = useQuery({
    queryKey: ["modeling", "data-domain", "detail", projectCode, selectedId],
    queryFn: () => dataDomainApi.getById<DataDomainRecord>(projectCode, selectedId),
    enabled: Boolean(projectCode && selectedId),
  });

  const records = listQuery.data || [];

  const openCreate = () => {
    setEditing(undefined);
    setFormOpen(true);
  };

  const openEdit = async (record: DataDomainRecord) => {
    if (!record.id || openingId) return;
    setOpeningId(record.id);
    try {
      const detail = await dataDomainApi.getById<DataDomainRecord>(projectCode, record.id);
      setEditing(detail);
      setFormOpen(true);
    } catch {
      toast.warning("获取数据域详情失败，请刷新列表后重试");
    } finally {
      setOpeningId("");
    }
  };

  const save = async (values: DataDomainFormValues) => {
    if (saving) return;
    const payload: Record<string, unknown> = { ...values };
    if (editing?.id) {
      payload.id = editing.id;
      payload.flag = editing.flag;
    }
    setSaving(true);
    try {
      if (editing?.id) {
        await dataDomainApi.update(projectCode, payload);
        toast.success("数据域已更新");
      } else {
        await dataDomainApi.create(projectCode, payload);
        toast.success("数据域已创建");
      }
      setFormOpen(false);
      setEditing(undefined);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: listQueryKey }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.businessProcessPage(projectCode) }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.businessProcessFilterOptions(projectCode) }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.businessProcessAll(projectCode) }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.dataDomainBusinessProcesses(projectCode) }),
      ]);
      if (selectedId) {
        await queryClient.invalidateQueries({ queryKey: ["modeling", "data-domain", "detail", projectCode, selectedId] });
      }
    } catch {
      toast.warning("保存数据域失败，请检查填写内容后重试");
    } finally {
      setSaving(false);
    }
  };

  const remove = async () => {
    if (!pendingDelete?.id || deleting || isSystemRecord(pendingDelete)) return;
    setDeleting(true);
    try {
      await dataDomainApi.remove(projectCode, pendingDelete.id);
      toast.success("数据域已删除");
      setPendingDelete(undefined);
      if (selectedId === pendingDelete.id) setSelectedId("");
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: listQueryKey }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.businessProcessPage(projectCode) }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.businessProcessFilterOptions(projectCode) }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.businessProcessAll(projectCode) }),
        queryClient.invalidateQueries({ queryKey: planningQueryKeys.dataDomainBusinessProcesses(projectCode) }),
        queryClient.invalidateQueries({ queryKey: ["modeling", "business-type", "related-domains", projectCode] }),
      ]);
    } catch {
      toast.warning("删除数据域失败，请检查该数据域下的业务过程及关联对象");
    } finally {
      setDeleting(false);
    }
  };

  const detail = detailQuery.data;
  return (
    <div className="flex min-h-0 flex-1 flex-col bg-[#f2f3f5]">
      {selectedId ? (
        detailQuery.isPending ? (
          <div className="flex min-h-0 flex-1 items-center justify-center bg-white text-xs text-[var(--yak-components-muted-text)]">
            <LoaderCircle size={15} className="mr-2 animate-spin" />正在加载数据域详情...
          </div>
        ) : detailQuery.isError || !detail ? (
          <div className="flex min-h-0 flex-1 flex-col items-center justify-center gap-3 bg-white text-xs text-[var(--yak-components-muted-text)]">
            <span>数据域详情加载失败</span>
            <div className="flex gap-2">
              <Button size="sm" variant="secondary" onClick={() => void detailQuery.refetch()}>重试</Button>
              <Button size="sm" variant="ghost" onClick={() => setSelectedId("")}>返回列表</Button>
            </div>
          </div>
        ) : (
          <DataDomainDetail
            projectCode={projectCode}
            record={detail}
            onBack={() => setSelectedId("")}
            onEditDomain={(record) => void openEdit(record)}
          />
        )
      ) : (
        <>
          <header className="shrink-0 bg-white px-5 py-4 shadow-[0_2px_8px_#0000000d]">
            <h1 className="m-0 text-xl font-bold leading-7 text-[#26282c]">数据域</h1>
            <p className="mb-0 mt-2 text-xs leading-5 text-[#626875]">
              数据域是指一个或多个业务过程或者维度的集合，可以结合企业业务划分设计，方便业务快速筛选数据。如交易域、日志域、门店域、教学域等。
            </p>
          </header>
          <main className="min-h-0 flex-1 overflow-y-auto p-5">
            {listQuery.isPending ? (
              <div className="flex min-h-[220px] items-center justify-center gap-2 text-xs text-[var(--yak-components-muted-text)]">
                <LoaderCircle size={15} className="animate-spin" />正在加载数据域...
              </div>
            ) : listQuery.isError ? (
              <div className="flex min-h-[220px] flex-col items-center justify-center gap-2 text-xs text-[var(--yak-components-muted-text)]">
                <span>数据域列表加载失败</span>
                <Button size="sm" variant="secondary" onClick={() => void listQuery.refetch()}>重试</Button>
              </div>
            ) : (
              <>
                <div
                  className="grid gap-5"
                  style={{ gridTemplateColumns: "repeat(auto-fill, minmax(230px, 1fr))" }}
                >
                  <SpaceAdmin><CreateDomainCard onClick={openCreate} /></SpaceAdmin>
                  {records.map((record) => (
                    <DataDomainCard
                      key={record.id}
                      record={record}
                      opening={openingId === record.id}
                      onOpen={(item) => setSelectedId(item.id || "")}
                      onEdit={(item) => void openEdit(item)}
                      onDelete={setPendingDelete}
                    />
                  ))}
                </div>
              </>
            )}
          </main>
        </>
      )}

      <DataDomainFormDialog
        open={formOpen}
        editing={editing}
        saving={saving}
        onClose={() => {
          if (!saving) {
            setFormOpen(false);
            setEditing(undefined);
          }
        }}
        onSubmit={(values) => void save(values)}
      />
      <Modal
        open={Boolean(pendingDelete)}
        centered
        width={420}
        title="删除数据域"
        onClose={() => {
          if (!deleting) setPendingDelete(undefined);
        }}
        footer={<>
          <Button size="sm" variant="secondary" isDisabled={deleting} onClick={() => setPendingDelete(undefined)}>取消</Button>
          <Button size="sm" variant="danger" isPending={deleting} onClick={() => void remove()}>删除</Button>
        </>}
      >
        <p className="text-sm leading-6 text-[var(--yak-components-muted-text)]">
          确定删除“{pendingDelete?.cnName || "当前数据域"}”吗？删除数据域也会同时删除其下的业务过程。
        </p>
      </Modal>
    </div>
  );
}

export default DataModelingDataDomainPage;
