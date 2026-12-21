import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  Modal,
  Skeleton,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { Folder, FolderPlus, Pencil, Plus, RefreshCw, Trash2 } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { useSearchParams } from "react-router-dom";

import {
  createQualityTemplate,
  createQualityTemplateFolder,
  deleteQualityTemplate,
  deleteQualityTemplateFolder,
  listQualityTemplateFolders,
  listQualityTemplates,
  updateQualityTemplate,
  updateQualityTemplateFolder,
  type DataQualityRuleTemplate,
  type DataQualityRuleTemplatePayload,
  type DataQualityTemplateFolder,
  type DataQualityTemplateFolderPayload,
} from "@/service/data-quality";
import { describeQualityRule } from "@/service/data-quality/presentation";
import { QualityLoadError } from "../components/quality-page-state";
import { QualityPageShell } from "../components/quality-page-shell";
import { formatDateTime, RULE_TYPE_LABELS } from "../presentation";
import { qualityKeys, useQualityScope } from "../query-keys";
import { FolderFormModal } from "./folder-form-modal";
import { collectDescendantIds } from "./model";
import { TemplateFormModal } from "./template-form-modal";

function parseFolderParam(search: URLSearchParams) {
  const raw = search.get("folder");
  const parsed = Number(raw);
  return raw && Number.isSafeInteger(parsed) && parsed > 0 ? parsed : undefined;
}

function sortFolders(folders: DataQualityTemplateFolder[]) {
  return [...folders].sort(
    (left, right) => (left.sortOrder ?? 0) - (right.sortOrder ?? 0) || left.id - right.id,
  );
}

function buildFolderItems(
  folders: DataQualityTemplateFolder[],
  rootKey: string,
  rootLabel: string,
  excludedIds?: Set<number>,
) {
  const sorted = sortFolders(folders);
  const childrenByParent = new Map<number, DataQualityTemplateFolder[]>();
  for (const folder of sorted) {
    const parentId = folder.parentId ?? 0;
    childrenByParent.set(parentId, [...(childrenByParent.get(parentId) ?? []), folder]);
  }
  const items: Record<string, string> = { [rootKey]: rootLabel };
  const walk = (parentId: number, depth: number) => {
    for (const folder of childrenByParent.get(parentId) ?? []) {
      if (excludedIds?.has(folder.id)) continue;
      items[String(folder.id)] = `${"　".repeat(depth)}${folder.folderName}`;
      walk(folder.id, depth + 1);
    }
  };
  walk(0, 0);
  return items;
}

function FolderTree({
  folders,
  selectedFolderId,
  onSelect,
}: {
  folders: DataQualityTemplateFolder[];
  selectedFolderId?: number;
  onSelect: (folderId?: number) => void;
}) {
  const childrenByParent = useMemo(() => {
    const map = new Map<number, DataQualityTemplateFolder[]>();
    for (const folder of sortFolders(folders)) {
      const parentId = folder.parentId ?? 0;
      map.set(parentId, [...(map.get(parentId) ?? []), folder]);
    }
    return map;
  }, [folders]);

  const renderNodes = (parentId: number, depth: number) => {
    return (childrenByParent.get(parentId) ?? []).map((folder) => {
      const active = selectedFolderId === folder.id;
      return (
        <div key={folder.id}>
          <button
            type="button"
            aria-current={active ? "true" : undefined}
            className={`flex h-8 w-full items-center gap-1.5 rounded px-2 text-left text-xs ${
              active
                ? "bg-[var(--yak-color-hover)] font-medium text-[var(--yak-color-primary)]"
                : "text-[var(--yak-components-panel-text)] hover:bg-[var(--yak-color-hover)]"
            }`}
            style={{ paddingLeft: 8 + depth * 14 }}
            onClick={() => onSelect(folder.id)}
          >
            <Folder size={14} className="shrink-0" />
            <span className="truncate">{folder.folderName}</span>
          </button>
          {renderNodes(folder.id, depth + 1)}
        </div>
      );
    });
  };

  const rootActive = !selectedFolderId;
  return (
    <div className="space-y-1">
      <button
        type="button"
        aria-current={rootActive ? "true" : undefined}
        className={`flex h-8 w-full items-center gap-1.5 rounded px-2 text-left text-xs ${
          rootActive
            ? "bg-[var(--yak-color-hover)] font-medium text-[var(--yak-color-primary)]"
            : "text-[var(--yak-components-panel-text)] hover:bg-[var(--yak-color-hover)]"
        }`}
        onClick={() => onSelect(undefined)}
      >
        <Folder size={14} className="shrink-0" />
        <span className="truncate">根目录 / 内置</span>
      </button>
      {renderNodes(0, 0)}
    </div>
  );
}

export function DataQualityTemplatesPage() {
  const scope = useQualityScope();
  const queryClient = useQueryClient();
  const [search, setSearch] = useSearchParams();
  const [keywordInput, setKeywordInput] = useState(search.get("keyword") ?? "");
  const selectedFolderId = parseFolderParam(search);
  const keyword = search.get("keyword")?.trim() ?? "";

  const [templateModalOpen, setTemplateModalOpen] = useState(false);
  const [editingTemplate, setEditingTemplate] = useState<DataQualityRuleTemplate>();
  const [folderModalOpen, setFolderModalOpen] = useState(false);
  const [editingFolder, setEditingFolder] = useState<DataQualityTemplateFolder>();
  const [deleteTarget, setDeleteTarget] = useState<
    | { kind: "template"; template: DataQualityRuleTemplate }
    | { kind: "folder"; folder: DataQualityTemplateFolder }
  >();

  useEffect(() => {
    setKeywordInput(keyword);
  }, [keyword]);

  const updateSearch = useCallback(
    (patch: { folderId?: number; keyword?: string }) => {
      setSearch(
        (current) => {
          const nextFolderId =
            patch.folderId !== undefined ? patch.folderId : parseFolderParam(current);
          const nextKeyword =
            patch.keyword !== undefined ? patch.keyword : (current.get("keyword") ?? "");
          const next = new URLSearchParams();
          if (nextFolderId) next.set("folder", String(nextFolderId));
          if (nextKeyword.trim()) next.set("keyword", nextKeyword.trim());
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );

  const foldersQuery = useQuery({
    queryKey: qualityKeys.templateFolders(scope),
    queryFn: ({ signal }) => listQualityTemplateFolders(signal),
    enabled: Boolean(scope),
  });
  const folders = useMemo(() => sortFolders(foldersQuery.data ?? []), [foldersQuery.data]);
  const selectedFolder = useMemo(
    () => folders.find((folder) => folder.id === selectedFolderId),
    [folders, selectedFolderId],
  );

  useEffect(() => {
    if (foldersQuery.isSuccess && selectedFolderId && !selectedFolder) {
      updateSearch({ folderId: 0 });
    }
  }, [foldersQuery.isSuccess, selectedFolder, selectedFolderId, updateSearch]);

  const templatesQuery = useQuery({
    queryKey: [...qualityKeys.templates(scope), selectedFolderId ?? "root", keyword],
    queryFn: ({ signal }) =>
      listQualityTemplates(
        {
          folderId: selectedFolderId,
          keyword: keyword || undefined,
          unfiled: selectedFolderId ? undefined : true,
        },
        signal,
      ),
    enabled: Boolean(scope),
  });
  const templates = templatesQuery.data ?? [];

  const templateFolderItems = useMemo(
    () => buildFolderItems(folders, "__root__", "根目录（不归档）"),
    [folders],
  );

  const folderParentItems = useMemo(() => {
    if (!editingFolder) {
      return buildFolderItems(folders, "0", "根目录");
    }
    const excluded = collectDescendantIds(folders, editingFolder.id);
    excluded.add(editingFolder.id);
    return buildFolderItems(folders, "0", "根目录", excluded);
  }, [editingFolder, folders]);

  const invalidateTemplates = async () => {
    await queryClient.invalidateQueries({ queryKey: qualityKeys.templates(scope) });
  };
  const invalidateFolders = async () => {
    await queryClient.invalidateQueries({ queryKey: qualityKeys.templateFolders(scope) });
  };

  const templateMutation = useMutation({
    mutationFn: ({
      templateId,
      payload,
    }: {
      templateId?: number;
      payload: DataQualityRuleTemplatePayload;
    }) =>
      templateId ? updateQualityTemplate(templateId, payload) : createQualityTemplate(payload),
    onSuccess: async () => {
      toast.success(editingTemplate ? "规则模板已更新" : "规则模板已创建");
      setTemplateModalOpen(false);
      setEditingTemplate(undefined);
      await invalidateTemplates();
    },
    onError: (error) => toast.error(error.message || "保存规则模板失败"),
  });

  const deleteTemplateMutation = useMutation({
    mutationFn: deleteQualityTemplate,
    onSuccess: async () => {
      toast.success("规则模板已删除");
      setDeleteTarget(undefined);
      await invalidateTemplates();
    },
    onError: (error) => toast.error(error.message || "删除规则模板失败"),
  });

  const folderMutation = useMutation({
    mutationFn: ({
      folderId,
      payload,
    }: {
      folderId?: number;
      payload: DataQualityTemplateFolderPayload;
    }) =>
      folderId
        ? updateQualityTemplateFolder(folderId, payload)
        : createQualityTemplateFolder(payload),
    onSuccess: async () => {
      toast.success(editingFolder ? "模板目录已更新" : "模板目录已创建");
      setFolderModalOpen(false);
      setEditingFolder(undefined);
      await Promise.all([invalidateFolders(), invalidateTemplates()]);
    },
    onError: (error) => toast.error(error.message || "保存模板目录失败"),
  });

  const deleteFolderMutation = useMutation({
    mutationFn: deleteQualityTemplateFolder,
    onSuccess: async () => {
      toast.success("模板目录已删除");
      setDeleteTarget(undefined);
      if (deleteTarget?.kind === "folder" && deleteTarget.folder.id === selectedFolderId) {
        updateSearch({ folderId: 0 });
      }
      await Promise.all([invalidateFolders(), invalidateTemplates()]);
    },
    onError: (error) => toast.error(error.message || "删除模板目录失败"),
  });

  const columns: TableColumns<DataQualityRuleTemplate> = [
    {
      key: "templateName",
      title: "模板",
      minWidth: 260,
      render: (_value, record) => (
        <div className="min-w-0">
          <div className="flex items-center gap-1.5">
            <span className="truncate text-[13px] font-medium text-[var(--yak-components-panel-text)]">
              {record.templateName}
            </span>
            {record.builtin ? <Badge>内置</Badge> : null}
            {record.enabled === false ? <Badge tone="warning">停用</Badge> : null}
          </div>
          <div className="truncate text-xs text-[var(--yak-components-muted-text)]">
            <span className="font-mono">{record.templateCode}</span>
            {record.description ? ` · ${record.description}` : ""}
          </div>
        </div>
      ),
    },
    {
      key: "ruleType",
      title: "规则类型",
      dataIndex: "ruleType",
      width: 110,
      render: (value) => RULE_TYPE_LABELS[value as keyof typeof RULE_TYPE_LABELS] ?? String(value),
    },
    {
      key: "defaults",
      title: "默认条件",
      minWidth: 180,
      render: (_value, record) => {
        const condition = describeQualityRule({
          ruleType: record.ruleType,
          comparisonOperator: record.comparisonOperator ?? "EQ",
          threshold: record.threshold ?? null,
          thresholdEnd: record.thresholdEnd ?? null,
          enumValues: record.enumValues ?? [],
          customSql: record.customSql ?? null,
        });
        return (
          <span
            className="block truncate font-mono text-xs text-[var(--yak-components-panel-text)]"
            title={condition}
          >
            {condition}
          </span>
        );
      },
    },
    {
      key: "folder",
      title: "目录",
      width: 140,
      ellipsis: true,
      render: (_value, record) => record.folderName || "根目录",
    },
    {
      key: "qualityDimension",
      title: "质量维度",
      dataIndex: "qualityDimension",
      width: 100,
      ellipsis: true,
    },
    {
      key: "updateTime",
      title: "更新时间",
      dataIndex: "updateTime",
      width: 168,
      render: (value) => formatDateTime(value as string | number | null),
    },
    {
      key: "actions",
      title: "操作",
      width: 130,
      align: "right",
      render: (_value, record) =>
        record.builtin ? (
          <span className="text-xs text-[var(--yak-components-muted-text)]">只读</span>
        ) : (
          <div className="flex items-center justify-end gap-1">
            <Button
              size="sm"
              variant="ghost"
              aria-label={`编辑模板 ${record.templateName}`}
              title="编辑模板"
              onClick={() => {
                setEditingTemplate(record);
                setTemplateModalOpen(true);
              }}
            >
              <Pencil size={14} />
            </Button>
            <Button
              size="sm"
              variant="ghost"
              className="text-[var(--yak-components-danger-text)]"
              aria-label={`删除模板 ${record.templateName}`}
              title="删除模板"
              onClick={() => setDeleteTarget({ kind: "template", template: record })}
            >
              <Trash2 size={14} />
            </Button>
          </div>
        ),
    },
  ];

  const deleting = deleteTemplateMutation.isPending || deleteFolderMutation.isPending;
  const modalPending = templateMutation.isPending || folderMutation.isPending;

  return (
    <QualityPageShell
      title="规则模板"
      extra={
        <div className="flex items-center gap-2">
          <Button
            size="sm"
            variant="secondary"
            onClick={() => {
              setEditingFolder(undefined);
              setFolderModalOpen(true);
            }}
          >
            <FolderPlus size={14} />
            新建目录
          </Button>
          <Button
            size="sm"
            variant="primary"
            onClick={() => {
              setEditingTemplate(undefined);
              setTemplateModalOpen(true);
            }}
          >
            <Plus size={14} />
            新建模板
          </Button>
          <Button
            size="sm"
            variant="secondary"
            isDisabled={templatesQuery.isFetching || foldersQuery.isFetching}
            onClick={() => {
              void foldersQuery.refetch();
              void templatesQuery.refetch();
            }}
          >
            <RefreshCw
              size={14}
              className={
                templatesQuery.isFetching || foldersQuery.isFetching ? "animate-spin" : undefined
              }
            />
            刷新
          </Button>
        </div>
      }
    >
      <div className="flex min-h-0 flex-1 gap-4">
        <aside className="w-[210px] shrink-0 border-r border-[var(--yak-components-panel-border)] pr-3">
          <div className="mb-2 flex items-center justify-between">
            <span className="text-xs font-medium text-[var(--yak-components-panel-text)]">
              模板目录
            </span>
          </div>
          {foldersQuery.isError ? (
            <QualityLoadError
              message={
                foldersQuery.error instanceof Error ? foldersQuery.error.message : "目录加载失败"
              }
              onRetry={() => void foldersQuery.refetch()}
            />
          ) : foldersQuery.isPending ? (
            <div className="space-y-2">
              {Array.from({ length: 5 }).map((_, index) => (
                <Skeleton key={index} className="h-8 rounded" />
              ))}
            </div>
          ) : (
            <FolderTree
              folders={folders}
              selectedFolderId={selectedFolderId}
              onSelect={(folderId) => updateSearch({ folderId: folderId ?? 0 })}
            />
          )}
        </aside>

        <div className="flex min-h-0 min-w-0 flex-1 flex-col">
          <div className="flex shrink-0 flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2">
              <div className="w-[280px]">
                <Input
                  size="small"
                  variant="outlined"
                  value={keywordInput}
                  aria-label="搜索规则模板"
                  placeholder="搜索模板名称或编码"
                  onChange={(event) => setKeywordInput(event.target.value)}
                  onKeyDown={(event) => {
                    if (event.key === "Enter") updateSearch({ keyword: keywordInput });
                  }}
                  onBlur={() => {
                    if (keywordInput.trim() !== keyword) updateSearch({ keyword: keywordInput });
                  }}
                />
              </div>
              {selectedFolder ? (
                <div className="flex items-center gap-1">
                  <span className="text-xs text-[var(--yak-components-muted-text)]">
                    当前目录：{selectedFolder.folderName}
                  </span>
                  <Button
                    size="sm"
                    variant="ghost"
                    aria-label="编辑当前目录"
                    title="编辑目录"
                    onClick={() => {
                      setEditingFolder(selectedFolder);
                      setFolderModalOpen(true);
                    }}
                  >
                    <Pencil size={14} />
                  </Button>
                  <Button
                    size="sm"
                    variant="ghost"
                    className="text-[var(--yak-components-danger-text)]"
                    aria-label="删除当前目录"
                    title="删除目录"
                    onClick={() => setDeleteTarget({ kind: "folder", folder: selectedFolder })}
                  >
                    <Trash2 size={14} />
                  </Button>
                </div>
              ) : null}
            </div>
            <span className="text-xs text-[var(--yak-components-muted-text)]">
              共 {templates.length} 个模板
            </span>
          </div>

          {templatesQuery.isError ? (
            <div className="mt-3">
              <QualityLoadError
                message={
                  templatesQuery.error instanceof Error
                    ? templatesQuery.error.message
                    : "规则模板加载失败"
                }
                onRetry={() => void templatesQuery.refetch()}
              />
            </div>
          ) : (
            <div className="mt-3 min-h-0 flex-1">
              <Table<DataQualityRuleTemplate>
                columns={columns}
                dataSource={templates}
                rowKey={(record) => record.id ?? `builtin:${record.templateCode}`}
                loading={templatesQuery.isPending || templatesQuery.isFetching}
                size="small"
                bordered
                pagination={false}
                emptyText="当前目录暂无规则模板"
              />
            </div>
          )}
        </div>
      </div>

      {templateModalOpen ? (
        <TemplateFormModal
          key={editingTemplate?.id ?? `new:${selectedFolderId ?? 0}`}
          template={editingTemplate}
          initialFolderId={selectedFolderId}
          folderItems={templateFolderItems}
          pending={modalPending}
          onClose={() => {
            if (!modalPending) {
              setTemplateModalOpen(false);
              setEditingTemplate(undefined);
            }
          }}
          onSubmit={(payload) =>
            templateMutation.mutate({ templateId: editingTemplate?.id ?? undefined, payload })
          }
        />
      ) : null}

      {folderModalOpen ? (
        <FolderFormModal
          key={editingFolder?.id ?? `new:${selectedFolderId ?? 0}`}
          folder={editingFolder}
          initialParentId={selectedFolderId ?? 0}
          folderItems={folderParentItems}
          pending={modalPending}
          onClose={() => {
            if (!modalPending) {
              setFolderModalOpen(false);
              setEditingFolder(undefined);
            }
          }}
          onSubmit={(payload) => folderMutation.mutate({ folderId: editingFolder?.id, payload })}
        />
      ) : null}

      {deleteTarget ? (
        <Modal
          open
          centered
          width={440}
          title={deleteTarget.kind === "template" ? "删除规则模板" : "删除模板目录"}
          onClose={() => {
            if (!deleting) setDeleteTarget(undefined);
          }}
          footer={
            <>
              <Button
                size="sm"
                variant="secondary"
                isDisabled={deleting}
                onClick={() => setDeleteTarget(undefined)}
              >
                取消
              </Button>
              <Button
                size="sm"
                variant="danger"
                isPending={deleting}
                isDisabled={deleting}
                onClick={() => {
                  if (deleteTarget.kind === "template") {
                    if (deleteTarget.template.id) {
                      deleteTemplateMutation.mutate(deleteTarget.template.id);
                    }
                  } else {
                    deleteFolderMutation.mutate(deleteTarget.folder.id);
                  }
                }}
              >
                确认删除
              </Button>
            </>
          }
        >
          <p className="text-sm leading-6 text-[var(--yak-components-panel-text)]">
            {deleteTarget.kind === "template"
              ? `确认删除规则模板「${deleteTarget.template.templateName}」吗？已使用该模板的监控规则会保留其快照。`
              : `确认删除模板目录「${deleteTarget.folder.folderName}」吗？仅空目录可以删除。`}
          </p>
        </Modal>
      ) : null}
    </QualityPageShell>
  );
}
