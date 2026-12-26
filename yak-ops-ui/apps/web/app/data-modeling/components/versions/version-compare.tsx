import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Button, Input, Modal } from "@yak-ops/yak-ui";
import { modelAssetApi, type Asset } from "@/service/data-modeling/assets";
import { useAuth } from "@/hooks/use-auth";
import { changes } from "./changes";

export function useModelAccess(projectCode: string) {
  const { currentUser } = useAuth();
  return useQuery({
    queryKey: ["modeling", "access", projectCode, currentUser?.id],
    queryFn: () => modelAssetApi.access(projectCode),
    enabled: Boolean(projectCode && currentUser?.id),
  });
}

export function VersionCompare({ asset, dirty }: { asset: Asset; dirty: boolean }) {
  const [open, setOpen] = useState(false);
  if (!asset.id) return null;
  return (
    <>
      <Button size="sm" variant="ghost" isDisabled={dirty} onClick={() => setOpen(true)}>
        版本对比
      </Button>
      {open && <CompareDialog asset={asset} close={() => setOpen(false)} />}
    </>
  );
}

function CompareDialog({ asset, close }: { asset: Asset; close: () => void }) {
  const [version, setVersion] = useState("");
  const query = useQuery({
    queryKey: ["modeling", "compare", asset.projectCode, asset.type, asset.id, version],
    queryFn: () => modelAssetApi.compare(asset, Number(version) || undefined),
    retry: false,
    gcTime: 0,
  });
  const info = query.data;
  const rows = info ? changes(info) : [];
  return (
    <Modal open centered width={820} title="版本对比" onClose={close}
      footer={<Button size="sm" variant="secondary" onClick={close}>关闭</Button>}
    >
      <div className="space-y-3 text-sm">
        <div className="flex flex-wrap items-center gap-3">
          <strong>{String(info?.current.cnName || "当前内容")}</strong>
          <span>{info?.version ? "V" + info.version + " → 当前内容" : "暂无历史版本"}</span>
          <Input
            className="ml-auto max-w-40"
            size="small"
            placeholder="指定对比版本号"
            value={version}
            onChange={(e) => setVersion(e.target.value.replace(/\D/g, ""))}
          />
        </div>
        {query.isError ? (
          <p role="alert">无法获取变更，请检查版本号或刷新重试。</p>
        ) : !info ? (
          <p>正在读取变更…</p>
        ) : (
          <div className="max-h-[45vh] overflow-auto">
            <table className="w-full table-fixed text-left text-xs">
              <thead className="sticky top-0 bg-[var(--yak-components-muted-bg)]">
                <tr>
                  {["变更", "字段 / 属性", "原内容", "当前内容"].map((text, i) => (
                    <th key={text} className={i === 0 ? "w-14 p-2" : "p-2"}>
                      {text}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {rows.map((r, i) => (
                  <tr key={i} className="border-b border-[var(--yak-components-panel-border)]">
                    <td
                      className={r.action === "删除" ? "p-2 text-[var(--yak-color-danger)]" : "p-2"}
                    >
                      {r.action}
                    </td>
                    {[r.key, r.before, r.after].map((v, j) => (
                      <td key={j} className="break-all p-2">
                        {v}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
            {!rows.length && <p className="p-4 text-center">没有结构或属性变更</p>}
          </div>
        )}
      </div>
    </Modal>
  );
}
