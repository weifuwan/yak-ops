import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Badge,
  Button,
  Input,
  Modal,
  SectionCard,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  toast,
} from "@yak-ops/yak-ui";
import { useState } from "react";

import {
  createDataServiceIpAccessRule,
  createDataServiceKey,
  deleteDataServiceIpAccessRule,
  deleteDataServiceKey,
  getDataServiceIpAccess,
  listDataServiceKeys,
  rotateDataServiceKey,
  setDataServiceAuthMode,
  setDataServiceIpAccessMode,
  setDataServiceKeyEnabled,
  type CreatedDataServiceKey,
  type DataServiceApi,
  type DataServiceAuthMode,
  type DataServiceIpAccessMode,
} from "@/service/data-service";

import { CopyButton } from "../components/copy-button";
import { keyExpiryText, keyLastUsedText } from "../shared";

const AUTH_MODES: Record<string, string> = { NONE: "无需鉴权", API_KEY: "API Key" };
const IP_MODES: Record<string, string> = {
  NONE: "不限制",
  ALLOWLIST: "白名单",
  DENYLIST: "黑名单",
};
const RULE_TYPES: Record<string, string> = { ALLOWLIST: "白名单", DENYLIST: "黑名单" };

export function AccessPanel({ api, scope }: { api: DataServiceApi; scope: string }) {
  const queryClient = useQueryClient();
  const [keyName, setKeyName] = useState("");
  const [keyRate, setKeyRate] = useState("60");
  const [created, setCreated] = useState<CreatedDataServiceKey>();
  const [ruleType, setRuleType] = useState("ALLOWLIST");
  const [networkCidr, setNetworkCidr] = useState("");
  const [busy, setBusy] = useState(false);

  const keysKey = ["data-service", scope, "keys", api.id] as const;
  const ipKey = ["data-service", scope, "ip-access", api.id] as const;
  const keysQuery = useQuery({ queryKey: keysKey, queryFn: () => listDataServiceKeys(api.id) });
  const ipQuery = useQuery({ queryKey: ipKey, queryFn: () => getDataServiceIpAccess(api.id) });

  const refresh = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: keysKey }),
      queryClient.invalidateQueries({ queryKey: ipKey }),
      queryClient.invalidateQueries({ queryKey: ["data-service", scope, "api", api.id] }),
      queryClient.invalidateQueries({ queryKey: ["data-service", scope, "apis"] }),
    ]);
  };

  const createKey = async () => {
    if (!keyName.trim()) {
      toast.error("请输入 Key 名称");
      return;
    }
    setBusy(true);
    try {
      const result = await createDataServiceKey(api.id, {
        name: keyName.trim(),
        rateLimitPerMinute: Number(keyRate) || 60,
      });
      setKeyName("");
      setCreated(result);
      await refresh();
    } finally {
      setBusy(false);
    }
  };

  const changeAuthMode = async (mode: string) => {
    await setDataServiceAuthMode(api.id, mode as DataServiceAuthMode);
    toast.success("鉴权模式已更新");
    await refresh();
  };

  const changeIpMode = async (mode: string) => {
    await setDataServiceIpAccessMode(api.id, mode as DataServiceIpAccessMode);
    toast.success("IP 访问策略已更新");
    await queryClient.invalidateQueries({ queryKey: ipKey });
  };

  const createRule = async () => {
    if (!networkCidr.trim()) {
      toast.error("请输入 IP 或 CIDR");
      return;
    }
    setBusy(true);
    try {
      await createDataServiceIpAccessRule(api.id, {
        ruleType: ruleType as "ALLOWLIST" | "DENYLIST",
        networkCidr: networkCidr.trim(),
        enabled: true,
      });
      setNetworkCidr("");
      await queryClient.invalidateQueries({ queryKey: ipKey });
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <SectionCard title="访问控制">
        <div className="flex flex-col gap-5">
          <div className="flex items-center gap-3">
            <span className="w-24 text-xs text-black/60">鉴权模式</span>
            <div className="w-48">
              <Select
                size="small"
                items={AUTH_MODES}
                value={api.authMode}
                onValueChange={(value) => void changeAuthMode(String(value))}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {Object.entries(AUTH_MODES).map(([value, label]) => (
                    <SelectItem key={value} value={value}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>

          <div>
            <div className="mb-2 flex flex-wrap items-center gap-2">
              <span className="text-sm font-medium">API Key</span>
              <div className="w-40">
                <Input
                  size="small"
                  variant="outlined"
                  placeholder="Key 名称"
                  aria-label="Key 名称"
                  value={keyName}
                  onChange={(event) => setKeyName(event.target.value)}
                />
              </div>
              <div className="w-28">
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
              <Button
                size="sm"
                variant="secondary"
                isPending={busy}
                onClick={() => void createKey()}
              >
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
                        await setDataServiceKeyEnabled(api.id, key.id, !key.enabled);
                        await refresh();
                      }}
                    >
                      {key.enabled ? "停用" : "启用"}
                    </Button>
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={async () => {
                        setCreated(await rotateDataServiceKey(api.id, key.id));
                        await refresh();
                      }}
                    >
                      轮换
                    </Button>
                    <Button
                      size="sm"
                      variant="secondary"
                      onClick={async () => {
                        await deleteDataServiceKey(api.id, key.id);
                        await refresh();
                      }}
                    >
                      删除
                    </Button>
                  </div>
                </div>
              ))}
              {keysQuery.data?.length === 0 ? (
                <div className="text-xs text-black/45">暂无 API Key</div>
              ) : null}
            </div>
          </div>

          <div>
            <div className="mb-2 flex items-center gap-3">
              <span className="text-sm font-medium">来源 IP 访问策略</span>
              <div className="w-40">
                <Select
                  size="small"
                  items={IP_MODES}
                  value={ipQuery.data?.mode ?? "NONE"}
                  onValueChange={(value) => void changeIpMode(String(value))}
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
            </div>
            <div className="mb-2 flex flex-wrap items-center gap-2">
              <div className="w-32">
                <Select
                  size="small"
                  items={RULE_TYPES}
                  value={ruleType}
                  onValueChange={(value) => setRuleType(String(value))}
                >
                  <SelectTrigger variant="outlined">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    {Object.entries(RULE_TYPES).map(([value, label]) => (
                      <SelectItem key={value} value={value}>
                        <SelectItemText>{label}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="w-60">
                <Input
                  size="small"
                  variant="outlined"
                  placeholder="IP 或 CIDR，例如 10.0.0.0/8"
                  value={networkCidr}
                  onChange={(event) => setNetworkCidr(event.target.value)}
                />
              </div>
              <Button
                size="sm"
                variant="secondary"
                isPending={busy}
                onClick={() => void createRule()}
              >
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
                      {RULE_TYPES[rule.ruleType] ?? rule.ruleType}
                    </Badge>
                    <span className="font-mono">{rule.networkCidr}</span>
                    {rule.description ? (
                      <span className="text-black/45">{rule.description}</span>
                    ) : null}
                    {rule.expiresAt ? (
                      <span className="text-black/45">到期：{keyExpiryText(rule.expiresAt)}</span>
                    ) : null}
                  </div>
                  <Button
                    size="sm"
                    variant="secondary"
                    onClick={async () => {
                      await deleteDataServiceIpAccessRule(api.id, rule.id);
                      await queryClient.invalidateQueries({ queryKey: ipKey });
                    }}
                  >
                    删除
                  </Button>
                </div>
              ))}
            </div>
          </div>
        </div>
      </SectionCard>
      <Modal
        open={Boolean(created)}
        onClose={() => setCreated(undefined)}
        title="API Key 已生成"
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
    </>
  );
}
