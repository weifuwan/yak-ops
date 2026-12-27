import { useQuery } from "@tanstack/react-query";
import { Button, Empty, Modal, toast } from "@yak-ops/yak-ui";
import { FileCode2, PanelLeftOpen, Plus, X } from "lucide-react";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { useUnsavedChanges } from "@/hooks/use-unsaved-changes";
import { listDataServices, type DataServiceApi } from "@/service/data-service";
import { DataServiceEditor } from "../editor/page";
import { CreateApiDialog, type ApiDraft } from "./api-properties";
import { CatalogPanel } from "./catalog-panel";
import { buildCatalog, type ApiEntry } from "./catalog";

type Tab = {
  key: string;
  apiId?: number;
  draft?: ApiDraft;
  title: string;
  dirty?: boolean;
  busy?: boolean;
};

async function loadCatalog(signal: AbortSignal) {
  const entries: ApiEntry[] = [];
  let pageNo = 1;
  while (true) {
    const page = await listDataServices({ pageNo, pageSize: 200 }, signal);
    for (const { id, name, path, enabled, directory } of page.totalList)
      entries.push({ id, name, path, enabled, directory });
    if (
      !page.totalList.length ||
      pageNo >= page.totalPage ||
      entries.length >= page.total ||
      (!page.totalPage && !page.total)
    )
      break;
    pageNo++;
  }
  return entries;
}

function readFolders(key: string): string[] {
  try {
    const paths: unknown = JSON.parse(localStorage.getItem(key) ?? "[]");
    if (Array.isArray(paths))
      return paths.filter((path) => typeof path === "string" && path.startsWith("/"));
  } catch {
    return [];
  }
  return [];
}

export function DataServiceWorkbench() {
  const { currentWorkspace } = useWorkspace();
  const { currentUser } = useAuth();
  if (!currentWorkspace || !currentUser) return null;
  const scope = currentUser.id + ":" + currentWorkspace.id;
  return <Workbench key={scope} scope={scope} owner={currentUser.name} />;
}

function Workbench({ scope, owner }: { scope: string; owner: string }) {
  const [search, setSearch] = useSearchParams();
  const requestedId = Number(search.get("apiId"));
  const [tabs, setTabs] = useState<Tab[]>([]);
  const [active, setActive] = useState("");
  const [collapsed, setCollapsed] = useState(() => window.innerWidth < 1024);
  const [newFolder, setNewFolder] = useState<string>();
  const [closing, setClosing] = useState<Tab>();
  const key = "yak-ops:data-service:folders:" + scope;
  const [folders, setFolders] = useState(() => readFolders(key));
  const sequence = useRef(0);
  const bar = useRef<HTMLDivElement>(null);
  const catalog = useQuery({
    queryKey: ["data-service", scope, "apis", "workbench"],
    queryFn: ({ signal }) => loadCatalog(signal),
  });
  const tree = useMemo(() => buildCatalog(catalog.data ?? [], folders), [catalog.data, folders]);
  const activeRef = useRef(active);
  activeRef.current = active;
  const current = tabs.find((t) => t.key === active);
  useUnsavedChanges(
    tabs.some((t) => t.dirty || t.busy),
    "工作区有未保存的 API，离开后将丢失修改。",
  );

  useEffect(() => {
    if (!Number.isSafeInteger(requestedId) || requestedId <= 0) return;
    const tabKey = "api:" + requestedId;
    setTabs((prev) =>
      prev.some((t) => t.key === tabKey)
        ? prev
        : [...prev, { key: tabKey, apiId: requestedId, title: "API " + requestedId }],
    );
    setActive(tabKey);
  }, [requestedId]);
  useEffect(() => {
    bar.current
      ?.querySelector("[aria-selected=true]")
      ?.scrollIntoView({ block: "nearest", inline: "nearest" });
  }, [active]);

  const syncTab = useCallback((key: string, title: string, dirty: boolean, busy: boolean) => {
    setTabs((prev) => prev.map((tab) => (tab.key === key ? { ...tab, title, dirty, busy } : tab)));
  }, []);
  const show = (tab?: Tab) => {
    setActive(tab?.key ?? "");
    setSearch(tab?.apiId ? { apiId: String(tab.apiId) } : {}, { replace: true });
  };
  const openApi = (id: number) => {
    const tabKey = "api:" + id;
    const tab = tabs.find((t) => t.key === tabKey) ?? {
      key: tabKey,
      apiId: id,
      title: catalog.data?.find((api) => api.id === id)?.name ?? "API " + id,
    };
    if (!tabs.includes(tab)) setTabs((prev) => [...prev, tab]);
    show(tab);
    if (window.innerWidth < 1024) setCollapsed(true);
  };
  const create = (draft: ApiDraft) => {
    const tab = {
      key: "draft:" + ++sequence.current,
      draft,
      title: draft.properties.name,
      dirty: true,
    };
    setTabs((prev) => [...prev, tab]);
    setNewFolder(undefined);
    if (window.innerWidth < 1024) setCollapsed(true);
    show(tab);
  };
  const close = (tab: Tab) => {
    const index = tabs.findIndex((t) => t.key === tab.key);
    setTabs((prev) => prev.filter((t) => t.key !== tab.key));
    if (tab.key === active) show(tabs[index + 1] ?? tabs[index - 1]);
    setClosing(undefined);
  };
  const saved = (tabKey: string, api: DataServiceApi) => {
    const tab = { key: "api:" + api.id, apiId: api.id, title: api.name };
    setTabs((prev) => prev.map((t) => (t.key === tabKey ? tab : t)));
    if (tabKey === activeRef.current) show(tab);
  };

  return (
    <div className="relative flex h-full min-w-0 overflow-hidden bg-white">
      {!collapsed && (
        <div className="h-full shrink-0 max-lg:absolute max-lg:inset-y-0 max-lg:left-0 max-lg:z-30 max-lg:shadow-xl">
          <CatalogPanel
            root={tree.root}
            activeId={current?.apiId}
            loading={catalog.isPending}
            failed={catalog.isError}
            refreshing={catalog.isFetching}
            onRefresh={() => void catalog.refetch()}
            onOpen={openApi}
            onNew={setNewFolder}
            onCollapse={() => setCollapsed(true)}
            folders={folders}
            onFolders={(paths) => {
              setFolders(paths);
              try {
                localStorage.setItem(key, JSON.stringify(paths));
              } catch {
                toast.warning("当前浏览器无法记住空分类");
              }
            }}
          />
        </div>
      )}
      <section className="flex min-w-0 flex-1 flex-col" aria-label="API 开发工作区">
        <div className="flex h-10 shrink-0 items-center gap-1 border-b border-black/10 bg-slate-50 px-2">
          {collapsed && (
            <Button
              isIconOnly
              size="sm"
              variant="ghost"
              title="展开分类树"
              aria-label="展开分类树"
              onClick={() => setCollapsed(false)}
            >
              <PanelLeftOpen size={15} />
            </Button>
          )}
          <div
            ref={bar}
            role="tablist"
            aria-label="打开的 API"
            className="flex h-full min-w-0 items-end gap-1 overflow-x-auto overflow-y-hidden [scrollbar-width:none]"
          >
            {tabs.map((tab) => (
              <div
                key={tab.key}
                className={`flex h-full max-w-56 shrink-0 items-center gap-1 border-t-2 px-2 text-xs ${tab.key === active ? "border-[var(--yak-color-primary)] bg-white text-[var(--yak-color-primary)]" : "border-transparent text-slate-600 hover:bg-black/5"}`}
              >
                <button
                  type="button"
                  role="tab"
                  aria-selected={tab.key === active}
                  title={tab.title}
                  className="flex h-full min-w-0 cursor-pointer items-center gap-2"
                  onClick={() => show(tab)}
                >
                  <FileCode2 size={15} className="shrink-0" />
                  <span className="truncate">{tab.title}</span>
                  {tab.dirty && (
                    <span title="未保存" className="size-1.5 shrink-0 rounded-full bg-amber-500" />
                  )}
                </button>
                <button
                  type="button"
                  disabled={tab.busy}
                  aria-label={"关闭 " + tab.title}
                  className="cursor-pointer rounded p-1 hover:bg-black/5 disabled:opacity-30"
                  onClick={() => (tab.dirty ? setClosing(tab) : close(tab))}
                >
                  <X size={12} />
                </button>
              </div>
            ))}
          </div>
          {tabs.length > 0 && (
            <Button
              isIconOnly
              size="sm"
              variant="ghost"
              aria-label="新建标签"
              title="新建 API"
              onClick={() => setNewFolder("")}
            >
              <Plus size={15} />
            </Button>
          )}
        </div>
        {!current && (
          <Empty
            className="flex-1"
            icon={<FileCode2 size={40} strokeWidth={1.3} />}
            title="开始开发 API"
            description="从左侧分类树打开 API，或新建一个 API。"
            action={
              <Button onClick={() => setNewFolder("")}>
                <Plus size={15} />
                新建 API
              </Button>
            }
          />
        )}
        {tabs.map((tab) => (
          <div key={tab.key} hidden={tab.key !== active} className="min-h-0 min-w-0 flex-1">
            <DataServiceEditor
              scope={scope}
              tabKey={tab.key}
              editId={tab.apiId}
              draft={tab.draft}
              folders={tree.options}
              onStatus={syncTab}
              onSaved={saved}
            />
          </div>
        ))}
      </section>
      {(newFolder !== undefined || search.has("new")) && (
        <CreateApiDialog
          directory={newFolder ?? ""}
          owner={owner}
          folders={tree.options}
          onCreate={create}
          onClose={() => {
            setNewFolder(undefined);
            if (search.has("new")) show(current);
          }}
        />
      )}
      {closing && (
        <Modal
          open
          centered
          width={420}
          title="关闭 API"
          onClose={() => setClosing(undefined)}
          footer={
            <>
              <Button size="sm" variant="secondary" onClick={() => setClosing(undefined)}>
                继续编辑
              </Button>
              <Button size="sm" variant="danger" onClick={() => close(closing)}>
                放弃修改
              </Button>
            </>
          }
        >
          <p className="break-words text-sm">「{closing.title}」的修改尚未保存，确定关闭吗？</p>
        </Modal>
      )}
    </div>
  );
}
