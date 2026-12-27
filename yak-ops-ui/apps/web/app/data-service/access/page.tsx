import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert,
  Badge,
  Button,
  Input,
  Modal,
  PageHeader,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Table,
  toast,
  type TableColumns,
} from "@yak-ops/yak-ui";
import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import {
  createDataServiceConsumer,
  createDataServiceConsumerIpAccessRule,
  createDataServiceConsumerKey,
  deleteDataServiceConsumer,
  deleteDataServiceConsumerIpAccessRule,
  deleteDataServiceConsumerKey,
  getDataServiceConsumerIpAccess,
  listDataServiceConsumerKeys,
  listDataServiceConsumers,
  listDataServices,
  rotateDataServiceConsumerKey,
  setDataServiceConsumerIpAccessMode,
  setDataServiceConsumerKeyEnabled,
  updateDataServiceConsumerAccess,
  type CreatedDataServiceKey,
  type DataServiceConsumer,
  type DataServiceIpAccessMode,
  type DataServiceIpAccessRule,
  type DataServiceKey,
} from "@/service/data-service";

import { CopyButton } from "../components/copy-button";
import { isValidIpOrCidr, keyExpiryText, keyLastUsedText } from "../shared";

const IP_MODES: Record<string, string> = {
  NONE: "不限制",
  ALLOWLIST: "白名单",
  DENYLIST: "黑名单",
};

export function DataServiceAccessPage() {
  const queryClient = useQueryClient();
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const scope =
    currentUser?.id && currentWorkspace?.id ? `${currentUser.id}:${currentWorkspace.id}` : "";
  const [search, setSearch] = useSearchParams();
  const [selectedId, setSelectedId] = useState<number | undefined>(() => {
    const value = Number(search.get("consumerId"));
    return Number.isSafeInteger(value) && value > 0 ? value : undefined;
  });
  const [name, setName] = useState("");
  const [rate, setRate] = useState("60");
  const [keyName, setKeyName] = useState("");
  const [keyRate, setKeyRate] = useState("");
  const [created, setCreated] = useState<CreatedDataServiceKey>();
  const [networkCidr, setNetworkCidr] = useState("");
  const [ruleType, setRuleType] = useState("ALLOWLIST");
  const [selectedApiIds, setSelectedApiIds] = useState<number[]>([]);
  const [scopeMode, setScopeMode] = useState<"ALL" | "SELECTED">("SELECTED");
  const [pendingDelete, setPendingDelete] = useState<DataServiceConsumer>();
  const [pendingKeyAction, setPendingKeyAction] = useState<{
    kind: "toggle" | "rotate" | "delete";
    key: DataServiceKey;
  }>();
  const [pendingIpRule, setPendingIpRule] = useState<DataServiceIpAccessRule>();

  const consumersKey = ["data-service", scope, "consumers"] as const;
  const consumersQuery = useQuery({
    queryKey: consumersKey,
    queryFn: ({ signal }) => listDataServiceConsumers(signal),
    enabled: Boolean(scope),
  });
  const apisQuery = useQuery({
    queryKey: ["data-service", scope, "apis", "all"],
    queryFn: ({ signal }) => listDataServices({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
  });
  const consumers = consumersQuery.data ?? [];
  const selected = consumers.find((item) => item.id === selectedId) ?? consumers[0];
  const apis = apisQuery.data?.totalList ?? [];

  useEffect(() => {
    if (!selected) return;
    setScopeMode(selected.accessScope);
    setSelectedApiIds(selected.apiIds);
    setKeyRate("");
    setNetworkCidr("");
  }, [selected?.id]);

  const consumerId = selected?.id;
  const keysKey = ["data-service", scope, "consumer-keys", consumerId] as const;
  const ipKey = ["data-service", scope, "consumer-ip", consumerId] as const;
  const keysQuery = useQuery({
    queryKey: keysKey,
    queryFn: () => listDataServiceConsumerKeys(consumerId as number),
    enabled: Boolean(consumerId),
  });
  const ipQuery = useQuery({
    queryKey: ipKey,
    queryFn: () => getDataServiceConsumerIpAccess(consumerId as number),
    enabled: Boolean(consumerId),
  });

  const refreshConsumers = async () => {
    await queryClient.invalidateQueries({ queryKey: ["data-service", scope] });
  };

  const selectConsumer = (id: number | undefined) => {
    setSelectedId(id);
    setSearch(
      (current) => {
        const next = new URLSearchParams(current);
        if (id) next.set("consumerId", String(id));
        else next.delete("consumerId");
        return next;
      },
      { replace: true },
    );
  };

  const createConsumer = async () => {
    if (!name.trim()) {
      toast.error("请输入调用方名称");
      return;
    }
    const consumer = await createDataServiceConsumer({
      name: name.trim(),
      defaultRateLimitPerMinute: Number(rate) || 60,
      enabled: true,
    });
    setName("");
    selectConsumer(consumer.id);
    await refreshConsumers();
  };

  const saveAccess = async () => {
    if (!selected) return;
    await updateDataServiceConsumerAccess(selected.id, {
      accessScope: scopeMode,
      apiIds: scopeMode === "SELECTED" ? selectedApiIds : [],
    });
    toast.success("API 授权已更新");
    await refreshConsumers();
  };

  const createKey = async () => {
    if (!selected || !keyName.trim()) {
      toast.error("请输入 Key 名称");
      return;
    }
    const rateText = keyRate.trim();
    if (
      rateText &&
      (!/^\d+$/.test(rateText) || Number(rateText) < 1 || Number(rateText) > 100000)
    ) {
      toast.error("每分钟调用限制必须在 1~100000 之间");
      return;
    }
    setCreated(
      await createDataServiceConsumerKey(selected.id, {
        name: keyName.trim(),
        rateLimitPerMinute: rateText ? Number(rateText) : undefined,
      }),
    );
    setKeyName("");
    setKeyRate("");
    await queryClient.invalidateQueries({ queryKey: keysKey });
  };

  const createIpRule = async () => {
    if (!selected || !networkCidr.trim()) {
      toast.error("请输入 IP 或 CIDR");
      return;
    }
    if (!isValidIpOrCidr(networkCidr)) {
      toast.error("IP 或 CIDR 格式无效");
      return;
    }
    await createDataServiceConsumerIpAccessRule(selected.id, {
      ruleType: ruleType as "ALLOWLIST" | "DENYLIST",
      networkCidr: networkCidr.trim(),
      enabled: true,
    });
    setNetworkCidr("");
    await queryClient.invalidateQueries({ queryKey: ipKey });
  };

  const confirmKeyAction = async () => {
    if (!selected || !pendingKeyAction) return;
    const { kind, key } = pendingKeyAction;
    if (kind === "toggle") {
      await setDataServiceConsumerKeyEnabled(selected.id, key.id, !key.enabled);
      toast.success(key.enabled ? "Key 已停用" : "Key 已启用");
    } else if (kind === "rotate") {
      setCreated(await rotateDataServiceConsumerKey(selected.id, key.id));
      toast.success("Key 已轮换，旧 Secret 立即失效");
    } else {
      await deleteDataServiceConsumerKey(selected.id, key.id);
      toast.success("Key 已删除");
    }
    setPendingKeyAction(undefined);
    await queryClient.invalidateQueries({ queryKey: keysKey });
  };

  const confirmDeleteIpRule = async () => {
    if (!selected || !pendingIpRule) return;
    await deleteDataServiceConsumerIpAccessRule(selected.id, pendingIpRule.id);
    toast.success("IP 规则已删除");
    setPendingIpRule(undefined);
    await queryClient.invalidateQueries({ queryKey: ipKey });
  };

  const consumerColumns: TableColumns<DataServiceConsumer> = [
    {
      key: "name",
      title: "调用方",
      minWidth: 160,
      render: (_v, r) => (
        <button
          type="button"
          className={
            r.id === selected?.id
              ? "cursor-pointer text-left font-medium text-[var(--yak-color-primary)] hover:underline"
              : "cursor-pointer text-left text-[var(--yak-color-primary)] hover:underline"
          }
          onClick={() => selectConsumer(r.id)}
        >
          {r.name}
        </button>
      ),
    },
    {
      key: "scope",
      title: "授权",
      width: 110,
      render: (_v, r) => (r.accessScope === "ALL" ? "全部 API" : `${r.apiCount} 个`),
    },
    {
      key: "keys",
      title: "Key（可用/全部）",
      width: 140,
      render: (_v, r) => `${r.activeKeyCount}/${r.keyCount}`,
    },
    {
      key: "rate",
      title: "默认限流",
      width: 110,
      render: (_v, r) => `${r.defaultRateLimitPerMinute} 次/分钟`,
    },
    {
      key: "ip",
      title: "IP 策略",
      width: 100,
      render: (_v, r) => IP_MODES[r.ipAccessMode] ?? r.ipAccessMode,
    },
    {
      key: "actions",
      title: "操作",
      width: 170,
      render: (_v, r) => (
        <div className="flex gap-1.5">
          <Link to={`/data-service/access/${r.id}`}>
            <Button size="sm" variant="secondary">
              详情与用量
            </Button>
          </Link>
          <Button size="sm" variant="secondary" onClick={() => setPendingDelete(r)}>
            删除
          </Button>
        </div>
      ),
    },
  ];

  return (
    <div className="flex min-h-full flex-col bg-white">
      <PageHeader
        title="API 调用方"
        description="管理调用方、凭证、API 授权范围与来源 IP 访问策略"
        bordered
        className="px-6 max-md:px-4"
      />
      <div className="flex flex-col gap-4 p-6 max-md:p-4">
        <SectionCard title="调用方">
          <div className="mb-3 flex flex-wrap items-center gap-2">
            <div className="w-48">
              <Input
                size="small"
                variant="outlined"
                placeholder="调用方名称"
                aria-label="调用方名称"
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </div>
            <div className="w-36">
              <Input
                size="small"
                variant="outlined"
                type="number"
                min={1}
                max={100000}
                placeholder="默认每分钟限流"
                aria-label="默认每分钟调用次数"
                value={rate}
                onChange={(event) => setRate(event.target.value)}
              />
            </div>
            <Button size="sm" variant="secondary" onClick={() => void createConsumer()}>
              新建调用方
            </Button>
          </div>
          <Table
            columns={consumerColumns}
            dataSource={consumers}
            rowKey="id"
            loading={consumersQuery.isPending}
            bordered
            pagination={false}
            emptyText="暂无调用方，先在上方创建一个"
          />
        </SectionCard>

        {selected ? (
          <>
            <SectionCard title={`API 授权 · ${selected.name}`}>
              <div className="flex flex-col gap-3">
                <div className="flex items-center gap-3">
                  <span className="w-20 text-xs text-black/60">授权范围</span>
                  <div className="w-40">
                    <Select
                      size="small"
                      items={{ ALL: "全部 API", SELECTED: "指定 API" }}
                      value={scopeMode}
                      onValueChange={(value) => setScopeMode(String(value) as "ALL" | "SELECTED")}
                    >
                      <SelectTrigger variant="outlined">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        <SelectItem value="ALL">
                          <SelectItemText>全部 API</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                        <SelectItem value="SELECTED">
                          <SelectItemText>指定 API</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                      </SelectContent>
                    </Select>
                  </div>
                </div>
                {scopeMode === "SELECTED" && selectedApiIds.length === 0 ? (
                  <Alert>
                    <span>尚未授权任何 API，该调用方的 Key 调用将返回 401。</span>
                  </Alert>
                ) : null}
                {scopeMode === "SELECTED" ? (
                  <div className="flex flex-wrap gap-3">
                    {apis.map((api) => (
                      <label key={api.id} className="flex items-center gap-2 text-xs">
                        <input
                          type="checkbox"
                          checked={selectedApiIds.includes(api.id)}
                          onChange={(event) => {
                            setSelectedApiIds((current) =>
                              event.target.checked
                                ? [...current, api.id]
                                : current.filter((id) => id !== api.id),
                            );
                          }}
                        />
                        <span>{api.name}</span>
                      </label>
                    ))}
                  </div>
                ) : null}
                <div>
                  <Button size="sm" variant="primary" onClick={() => void saveAccess()}>
                    保存授权
                  </Button>
                </div>
              </div>
            </SectionCard>

            <SectionCard title="调用方 Key">
              <div className="mb-3 flex flex-wrap items-center gap-2">
                <div className="w-44">
                  <Input
                    size="small"
                    variant="outlined"
                    placeholder="Key 名称"
                    aria-label="Key 名称"
                    value={keyName}
                    onChange={(event) => setKeyName(event.target.value)}
                  />
                </div>
                <div className="w-44">
                  <Input
                    size="small"
                    variant="outlined"
                    type="number"
                    min={1}
                    max={100000}
                    placeholder={`默认 ${selected.defaultRateLimitPerMinute} 次/分钟`}
                    aria-label="每分钟调用次数"
                    value={keyRate}
                    onChange={(event) => setKeyRate(event.target.value)}
                  />
                </div>
                <Button size="sm" variant="secondary" onClick={() => void createKey()}>
                  创建 Key
                </Button>
              </div>
              <div className="flex flex-col gap-1.5">
                {(keysQuery.data ?? []).map((key) => (
                  <div
                    key={key.id}
                    className="flex flex-wrap items-center justify-between gap-2 rounded border border-black/5 px-3 py-2 text-xs"
                  >
                    <div className="flex flex-col gap-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-medium">{key.name}</span>
                        <Badge tone={key.enabled ? "success" : "neutral"}>
                          {key.enabled ? "启用" : "停用"}
                        </Badge>
                        <span className="font-mono text-black/50">{key.keyPrefix}...</span>
                        <span className="text-black/45">{key.rateLimitPerMinute} 次/分钟</span>
                      </div>
                      <div className="flex flex-wrap gap-3 text-[11px] text-black/45">
                        <span>到期：{keyExpiryText(key.expiresAt)}</span>
                        <span>最近使用：{keyLastUsedText(key.lastUsedAt)}</span>
                      </div>
                    </div>
                    <div className="flex gap-1.5">
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() => setPendingKeyAction({ kind: "toggle", key })}
                      >
                        {key.enabled ? "停用" : "启用"}
                      </Button>
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() => setPendingKeyAction({ kind: "rotate", key })}
                      >
                        轮换
                      </Button>
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() => setPendingKeyAction({ kind: "delete", key })}
                      >
                        删除
                      </Button>
                    </div>
                  </div>
                ))}
                {keysQuery.data?.length === 0 ? (
                  <div className="text-xs text-black/45">暂无 Key</div>
                ) : null}
              </div>
            </SectionCard>

            <SectionCard title="调用方 IP 访问策略">
              <div className="mb-3 flex flex-wrap items-center gap-2">
                <div className="w-36">
                  <Select
                    size="small"
                    items={IP_MODES}
                    value={ipQuery.data?.mode ?? "NONE"}
                    onValueChange={async (value) => {
                      await setDataServiceConsumerIpAccessMode(
                        selected.id,
                        String(value) as DataServiceIpAccessMode,
                      );
                      await queryClient.invalidateQueries({ queryKey: ipKey });
                    }}
                  >
                    <SelectTrigger variant="outlined">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {Object.entries(IP_MODES).map(([value, label]) => (
                        <SelectItem key={value} value={value}>
                          <SelectItemText>{label}</SelectItemText>
                          <SelectItemIndicator />
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                <div className="w-32">
                  <Select
                    size="small"
                    items={{ ALLOWLIST: "白名单", DENYLIST: "黑名单" }}
                    value={ruleType}
                    onValueChange={(value) => setRuleType(String(value))}
                  >
                    <SelectTrigger variant="outlined">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="ALLOWLIST">
                        <SelectItemText>白名单</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                      <SelectItem value="DENYLIST">
                        <SelectItemText>黑名单</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    </SelectContent>
                  </Select>
                </div>
                <div className="w-56">
                  <Input
                    size="small"
                    variant="outlined"
                    placeholder="IP 或 CIDR"
                    value={networkCidr}
                    onChange={(event) => setNetworkCidr(event.target.value)}
                  />
                </div>
                <Button size="sm" variant="secondary" onClick={() => void createIpRule()}>
                  添加规则
                </Button>
              </div>
              <div className="flex flex-col gap-1.5">
                {(ipQuery.data?.rules ?? []).map((rule) => (
                  <div
                    key={rule.id}
                    className="flex items-center justify-between rounded border border-black/5 px-3 py-1.5 text-xs"
                  >
                    <div className="flex items-center gap-2">
                      <Badge tone={rule.ruleType === "ALLOWLIST" ? "success" : "danger"}>
                        {rule.ruleType === "ALLOWLIST" ? "白名单" : "黑名单"}
                      </Badge>
                      <span className="font-mono">{rule.networkCidr}</span>
                      {rule.expiresAt ? (
                        <span className="text-black/45">到期：{keyExpiryText(rule.expiresAt)}</span>
                      ) : null}
                    </div>
                    <Button size="sm" variant="secondary" onClick={() => setPendingIpRule(rule)}>
                      删除
                    </Button>
                  </div>
                ))}
              </div>
            </SectionCard>
          </>
        ) : null}
      </div>

      <Modal
        open={Boolean(created)}
        onClose={() => setCreated(undefined)}
        title="调用方 Key 已生成"
        footer={
          <div className="flex justify-end">
            <Button size="sm" variant="primary" onClick={() => setCreated(undefined)}>
              我已保存
            </Button>
          </div>
        }
      >
        <p className="mb-2 text-xs text-black/60">
          Secret 只显示这一次，关闭后无法再次查看，请立即复制保存。
        </p>
        <div className="flex items-start gap-2">
          <pre className="min-w-0 flex-1 overflow-auto rounded bg-black/5 p-3 text-xs">
            {created?.secret}
          </pre>
          <CopyButton
            text={created?.secret ?? ""}
            label="复制 Secret"
            successMessage="Secret 已复制"
            variant="primary"
          />
        </div>
      </Modal>

      <Modal
        open={Boolean(pendingDelete)}
        onClose={() => setPendingDelete(undefined)}
        title="删除调用方"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingDelete(undefined)}>
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              onClick={async () => {
                if (!pendingDelete) return;
                await deleteDataServiceConsumer(pendingDelete.id);
                setPendingDelete(undefined);
                if (selectedId === pendingDelete.id) selectConsumer(undefined);
                await refreshConsumers();
              }}
            >
              删除
            </Button>
          </div>
        }
      >
        <p className="text-sm">
          确认删除调用方「{pendingDelete?.name}」？其 Key、IP 规则和 API 授权将一并清理。
        </p>
      </Modal>

      <Modal
        open={Boolean(pendingKeyAction)}
        onClose={() => setPendingKeyAction(undefined)}
        title={
          pendingKeyAction?.kind === "rotate"
            ? "轮换调用方 Key"
            : pendingKeyAction?.kind === "delete"
              ? "删除调用方 Key"
              : pendingKeyAction?.key.enabled
                ? "停用调用方 Key"
                : "启用调用方 Key"
        }
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingKeyAction(undefined)}>
              取消
            </Button>
            <Button
              size="sm"
              variant={
                pendingKeyAction?.kind === "toggle" && !pendingKeyAction.key.enabled
                  ? "primary"
                  : "danger"
              }
              onClick={() => void confirmKeyAction()}
            >
              确认
            </Button>
          </div>
        }
      >
        <p className="text-sm">
          {pendingKeyAction?.kind === "rotate"
            ? `轮换「${pendingKeyAction.key.name}」后旧 Secret 立即失效，调用方需要更新为新 Secret。`
            : pendingKeyAction?.kind === "delete"
              ? `删除「${pendingKeyAction?.key.name}」后该 Key 立即失效且不可恢复。`
              : pendingKeyAction?.key.enabled
                ? `停用「${pendingKeyAction?.key.name}」后使用该 Key 的调用将立即返回 401。`
                : `重新启用「${pendingKeyAction?.key.name}」？`}
        </p>
      </Modal>

      <Modal
        open={Boolean(pendingIpRule)}
        onClose={() => setPendingIpRule(undefined)}
        title="删除 IP 访问规则"
        footer={
          <div className="flex justify-end gap-2">
            <Button size="sm" variant="secondary" onClick={() => setPendingIpRule(undefined)}>
              取消
            </Button>
            <Button size="sm" variant="danger" onClick={() => void confirmDeleteIpRule()}>
              删除
            </Button>
          </div>
        }
      >
        <p className="text-sm">
          确认删除 IP 规则「{pendingIpRule?.networkCidr}」？删除后该规则立即失效。
        </p>
      </Modal>
    </div>
  );
}
