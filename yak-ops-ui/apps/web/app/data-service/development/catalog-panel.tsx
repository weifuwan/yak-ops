import { Button, Empty, Input, Modal, Spinner, toast } from "@yak-ops/yak-ui";
import {
  ChevronDown,
  ChevronRight,
  FileCode2,
  FilePlus2,
  Folder,
  FolderOpen,
  FolderPlus,
  PanelLeftClose,
  RefreshCw,
  Search,
  Trash2,
} from "lucide-react";
import { useState } from "react";
import { searchCatalog, type ApiFolder } from "./catalog";

export function CatalogPanel({
  root,
  activeId,
  loading,
  refreshing,
  failed,
  onRefresh,
  onOpen,
  onNew,
  onCollapse,
  onFolders,
  folders,
}: {
  root: ApiFolder;
  activeId?: number;
  loading: boolean;
  refreshing: boolean;
  failed: boolean;
  onRefresh: () => void;
  onOpen: (id: number) => void;
  onNew: (path: string) => void;
  onCollapse: () => void;
  folders: string[];
  onFolders: (paths: string[]) => void;
}) {
  const [search, setSearch] = useState("");
  const [current, setCurrent] = useState("");
  const [closed, setClosed] = useState(new Set<string>());
  const [parent, setParent] = useState<string>();
  const [name, setName] = useState("");
  const [remove, setRemove] = useState<string>();
  const keyword = search.trim().toLowerCase();
  const filtered = searchCatalog(root, keyword);
  function addFolder() {
    const label = name.trim();
    if (!label || label.includes("/") || label === "." || label === "..")
      return toast.error("请输入有效的单级分类名称，不含 /");
    const path = parent + "/" + label;
    if (path.length > 128) return toast.error("分类路径不能超过 128 个字符");
    if (folders.includes(path) || rootContains(root, path)) return toast.error("同级分类已存在");
    onFolders([...folders, path]);
    setCurrent(path);
    setClosed(new Set());
    setParent(undefined);
    setSearch("");
  }
  function branch(node: ApiFolder) {
    const open = Boolean(keyword) || !closed.has(node.path);
    const selected = current === node.path;
    const Expand = open ? ChevronDown : ChevronRight;
    const Icon = open ? FolderOpen : Folder;
    const removable =
      !keyword && !node.children.length && !node.apis.length && folders.includes(node.path);
    return (
      <div key={node.path} className="min-w-0">
        <div
          className={`group flex h-8 items-center gap-0.5 rounded px-1 hover:bg-black/5 ${selected ? "bg-black/[0.035]" : ""}`}
        >
          <button
            type="button"
            aria-expanded={open}
            title={node.path || node.label}
            className="flex h-full min-w-0 flex-1 cursor-pointer items-center gap-1.5 text-left"
            onClick={() => {
              setCurrent(node.path);
              const next = new Set(closed);
              if (open) next.add(node.path);
              else next.delete(node.path);
              setClosed(next);
            }}
          >
            <Expand size={13} className="shrink-0 text-slate-500" />
            <Icon size={15} className="shrink-0 text-amber-500" />
            <span className="truncate">{node.label}</span>
          </button>
          <div className="hidden shrink-0 items-center group-hover:flex group-focus-within:flex">
            <Button
              size="sm"
              variant="ghost"
              isIconOnly
              title="新建子分类"
              aria-label={node.label + " 下新建子分类"}
              onClick={() => {
                setParent(node.path);
                setName("");
              }}
            >
              <FolderPlus size={13} />
            </Button>
            <Button
              size="sm"
              variant="ghost"
              isIconOnly
              title="新建 API"
              aria-label={node.label + " 下新建 API"}
              onClick={() => onNew(node.path)}
            >
              <FilePlus2 size={13} />
            </Button>
            {removable && (
              <Button
                size="sm"
                variant="ghost"
                isIconOnly
                title="删除空分类"
                aria-label={"删除空分类 " + node.label}
                onClick={() => setRemove(node.path)}
              >
                <Trash2 size={13} />
              </Button>
            )}
          </div>
        </div>
        {open && (
          <div className="ml-3 min-w-0 border-l border-black/5 pl-1">
            {node.children.map(branch)}
            {node.apis.map((api) => (
              <button
                type="button"
                key={api.id}
                aria-current={api.id === activeId ? "page" : undefined}
                title={api.name + " · " + api.path}
                className="flex h-8 w-full min-w-0 cursor-pointer items-center gap-2 rounded px-2 text-left hover:bg-black/5 aria-[current=page]:bg-blue-50 aria-[current=page]:text-[var(--yak-color-primary)]"
                onClick={() => onOpen(api.id)}
              >
                <FileCode2 size={15} className="shrink-0 text-[var(--yak-color-primary)]" />
                <span className="min-w-0 flex-1 truncate">{api.name}</span>
                <span
                  aria-label={api.enabled ? "运行中" : "未上线"}
                  title={api.enabled ? "运行中" : "未上线"}
                  className={`size-1.5 shrink-0 rounded-full ${api.enabled ? "bg-emerald-500" : "bg-slate-300"}`}
                />
              </button>
            ))}
          </div>
        )}
      </div>
    );
  }
  return (
    <aside className="flex h-full w-[252px] shrink-0 flex-col border-r border-black/10 bg-white text-xs max-xl:w-[222px]">
      <div className="flex h-10 shrink-0 items-center gap-0.5 px-2">
        <h2 className="ml-1 flex-1 text-[13px] font-semibold">API 分类</h2>
        <Button
          size="sm"
          isIconOnly
          variant="ghost"
          aria-label="新建分类"
          title="新建分类"
          onClick={() => {
            setParent(current);
            setName("");
          }}
        >
          <FolderPlus size={15} />
        </Button>
        <Button
          size="sm"
          isIconOnly
          variant="ghost"
          aria-label="新建 API"
          title="新建 API"
          onClick={() => onNew(current)}
        >
          <FilePlus2 size={15} />
        </Button>
        <Button
          size="sm"
          isIconOnly
          variant="ghost"
          aria-label="刷新分类"
          title="刷新"
          onClick={onRefresh}
        >
          <RefreshCw size={14} className={refreshing ? "animate-spin" : ""} />
        </Button>
        <Button
          size="sm"
          isIconOnly
          variant="ghost"
          aria-label="收起分类树"
          title="收起分类树"
          onClick={onCollapse}
        >
          <PanelLeftClose size={14} />
        </Button>
      </div>
      <div className="relative mx-3 my-2">
        <Search size={14} className="pointer-events-none absolute top-2 left-2 text-slate-400" />
        <Input
          size="small"
          className="pl-7"
          aria-label="搜索 API"
          placeholder="搜索名称、路径或 ID"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
      </div>
      <div className="min-h-0 flex-1 overflow-auto px-2 pb-4">
        {loading ? (
          <div className="p-4 text-center">
            <Spinner label="加载分类" />
          </div>
        ) : failed ? (
          <Empty
            title="分类加载失败"
            action={
              <Button size="sm" onClick={onRefresh}>
                重试
              </Button>
            }
          />
        ) : filtered ? (
          branch(filtered)
        ) : (
          <Empty description="没有匹配的 API 或分类" />
        )}
      </div>
      {parent !== undefined && (
        <Modal
          open
          title="新建分类"
          width={430}
          onClose={() => setParent(undefined)}
          footer={
            <>
              <Button size="sm" variant="secondary" onClick={() => setParent(undefined)}>
                取消
              </Button>
              <Button size="sm" onClick={addFolder}>
                确定
              </Button>
            </>
          }
        >
          <div className="space-y-3 text-xs">
            <p className="break-all text-slate-500">上级分类　{parent || "根目录"}</p>
            <Input
              size="small"
              variant="outlined"
              aria-label="分类名称"
              placeholder="请输入分类名称"
              value={name}
              onChange={(e) => setName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter" && !e.nativeEvent.isComposing) addFolder();
              }}
            />
          </div>
        </Modal>
      )}
      {remove && (
        <Modal
          open
          title="删除空分类"
          width={420}
          onClose={() => setRemove(undefined)}
          footer={
            <>
              <Button size="sm" variant="secondary" onClick={() => setRemove(undefined)}>
                取消
              </Button>
              <Button
                size="sm"
                variant="danger"
                onClick={() => {
                  onFolders(folders.filter((path) => path !== remove));
                  setCurrent("");
                  setRemove(undefined);
                }}
              >
                删除
              </Button>
            </>
          }
        >
          <p className="break-all text-sm">确认删除空分类「{remove}」？</p>
        </Modal>
      )}
    </aside>
  );
}

function rootContains(node: ApiFolder, path: string): boolean {
  return node.path === path || node.children.some((child) => rootContains(child, path));
}
