import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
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
} from "@/service/data-service";

import { CopyButton } from "../components/copy-button";
import { keyExpiryText, keyLastUsedText } from "../shared";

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
  const [keyRate, setKeyRate] = useState("60");
  const [created, setCreated] = useState<CreatedDataServiceKey>();
  const [networkCidr, setNetworkCidr] = useState("");
  const [ruleType, setRuleType] = useState("ALLOWLIST");
  const [selectedApiIds, setSelectedApiIds] = useState<number[]>([]);
  const [scopeMode, setScopeMode] = useState<"ALL" | "SELECTED">("SELECTED");
  const [pendingDelete, setPendingDelete] = useState<DataServiceConsumer>();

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
    setCreated(
      await createDataServiceConsumerKey(selected.id, {
        name: keyName.trim(),
        rateLimitPerMinute: Number(keyRate) || 60,
      }),
    );
    setKeyName("");
    await queryClient.invalidateQueries({ queryKey: keysKey });
  };

  const createIpRule = async () => {
    if (!selected || !networkCidr.trim()) {
      toast.error("请输入 IP 或 CIDR");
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
      title: "Key",
      width: 100,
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
        title="API 调用"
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
                <div className="w-32">
                  <Input
                    size="small"
                    variant="outlined"
                    type="number"
                    min={1}
                    max={100000}
                    placeholder="每分钟限流"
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
                        onClick={async () => {
                          await setDataServiceConsumerKeyEnabled(selected.id, key.id, !key.enabled);
                          await queryClient.invalidateQueries({ queryKey: keysKey });
                        }}
                      >
                        {key.enabled ? "停用" : "启用"}
                      </Button>
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={async () => {
                          setCreated(await rotateDataServiceConsumerKey(selected.id, key.id));
                          await queryClient.invalidateQueries({ queryKey: keysKey });
                        }}
                      >
                        轮换
                      </Button>
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={async () => {
                          await deleteDataServiceConsumerKey(selected.id, key.id);
                          await queryClient.invalidateQueries({ queryKey: keysKey });
                        }}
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
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={async () => {
                        await deleteDataServiceConsumerIpAccessRule(selected.id, rule.id);
                        await queryClient.invalidateQueries({ queryKey: ipKey });
                      }}
                    >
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
    </div>
  );
}
