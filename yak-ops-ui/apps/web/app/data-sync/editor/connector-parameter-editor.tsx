import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Button,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
  Switch,
} from "@yak-ops/yak-ui";

import {
  getDataSyncConnectorOptions,
  type DataSyncConnectorDirection,
  type DataSyncConnectorOption,
} from "@/service/data-sync";

type Endpoint = "source" | "sink";

interface ConnectorParameterEditorProps {
  endpoint: Endpoint;
  direction: DataSyncConnectorDirection;
  dbType: string;
  connectorType: string;
  values: Record<string, unknown>;
  onChange: (endpoint: Endpoint, key: string, value: unknown, defaultValue: unknown) => void;
  onReset: (endpoint: Endpoint, key: string) => void;
}

export function ConnectorParameterEditor({
  endpoint,
  direction,
  dbType,
  connectorType,
  values,
  onChange,
  onReset,
}: ConnectorParameterEditorProps) {
  const query = useQuery({
    queryKey: ["data-sync-connector-options", direction, dbType, connectorType],
    queryFn: () => getDataSyncConnectorOptions(direction, dbType, connectorType),
    enabled: Boolean(dbType && connectorType),
  });

  const options = query.data?.options ?? [];
  const prefixes = query.data?.customOptionPrefixes ?? [];
  const prefixKey = prefixes.join("|");
  const optionKeys = useMemo(() => new Set(options.map((option) => option.key)), [options]);
  const groups = useMemo(() => {
    const result = new Map<string, { label: string; options: DataSyncConnectorOption[] }>();
    for (const option of options) {
      const key = option.group || "general";
      const group = result.get(key) ?? { label: option.groupLabel || "通用", options: [] };
      group.options.push(option);
      result.set(key, group);
    }
    return Array.from(result.entries());
  }, [options]);

  const [customPrefix, setCustomPrefix] = useState("");
  const [customKey, setCustomKey] = useState("");
  const [customValue, setCustomValue] = useState("");
  const [customError, setCustomError] = useState("");

  useEffect(() => {
    if (!prefixes.includes(customPrefix)) setCustomPrefix(prefixes[0] ?? "");
  }, [prefixKey, customPrefix]);

  const customEntries = Object.entries(values)
    .filter(([key]) => !optionKeys.has(key) && prefixes.some((prefix) => key.startsWith(prefix)))
    .sort(([left], [right]) => left.localeCompare(right));

  const addCustomOption = () => {
    const suffix = customKey.trim();
    if (!customPrefix || !suffix || !customValue.trim()) {
      setCustomError("请填写参数名称和值");
      return;
    }
    if (/\s/.test(suffix) || suffix.startsWith(".")) {
      setCustomError("参数名称不能包含空格或以点开头");
      return;
    }
    const normalizedKey = suffix.replace(/[_-]/g, "").toLowerCase();
    if (["password", "passwd", "token", "secret", "accesskey", "apikey", "privatekey", "credentials"]
      .some((part) => normalizedKey.includes(part))) {
      setCustomError("敏感凭据请配置在数据源中");
      return;
    }
    const key = customPrefix + suffix;
    if (optionKeys.has(key) || Object.prototype.hasOwnProperty.call(values, key)) {
      setCustomError("该参数已经存在");
      return;
    }
    setCustomError("");
    onChange(endpoint, key, customValue.trim(), undefined);
    setCustomKey("");
    setCustomValue("");
  };

  if (query.isPending) {
    return <div className="py-8 text-center text-xs text-[var(--yak-components-muted-text)]">正在加载连接器参数定义…</div>;
  }

  if (query.isError) {
    return (
      <div className="flex items-center justify-center gap-2 py-8 text-xs text-[var(--yak-color-danger)]">
        <span>参数定义加载失败</span>
        <Button size="sm" variant="secondary" onClick={() => void query.refetch()}>重试</Button>
      </div>
    );
  }

  if (options.length === 0 && prefixes.length === 0) {
    return <div className="py-8 text-center text-xs text-[var(--yak-components-muted-text)]">当前连接器暂无可配置的高级参数。</div>;
  }

  return (
    <div className="space-y-4">
      {groups.map(([groupKey, group]) => (
        <section key={groupKey} className="space-y-2">
          <div className="text-xs font-medium text-[var(--yak-components-field-label)]">{group.label}</div>
          <div className="overflow-hidden border border-[var(--yak-components-panel-border)]">
            <div className="grid grid-cols-[200px_220px_minmax(0,1fr)] bg-[var(--yak-color-hover)] text-xs font-medium text-[var(--yak-components-field-label)]">
              <div className="px-3 py-2">参数名称</div>
              <div className="border-l border-[var(--yak-components-panel-border)] px-3 py-2">参数值</div>
              <div className="border-l border-[var(--yak-components-panel-border)] px-3 py-2">参数说明</div>
            </div>
            {group.options.map((option) => (
              <OptionRow key={option.key} endpoint={endpoint} option={option} values={values}
                onChange={onChange} onReset={onReset} />
            ))}
          </div>
        </section>
      ))}

      {prefixes.length > 0 ? (
        <section className="space-y-2">
          <div className="text-xs font-medium text-[var(--yak-components-field-label)]">自定义参数</div>
          <div className="overflow-hidden border border-[var(--yak-components-panel-border)]">
            {customEntries.map(([key, value]) => (
              <div key={key} className="grid grid-cols-[minmax(0,1fr)_220px_56px] items-center gap-2 border-b border-[var(--yak-components-panel-border)] px-3 py-2 last:border-b-0">
                <div className="break-all text-xs text-[var(--yak-components-panel-text)]">{key}</div>
                <Input size="small" variant="outlined" value={String(value ?? "")} aria-label={key}
                  onChange={(event) => onChange(endpoint, key, event.target.value, undefined)} />
                <Button size="sm" variant="ghost" onClick={() => onReset(endpoint, key)}>删除</Button>
              </div>
            ))}
            <div className="space-y-2 border-t border-[var(--yak-components-panel-border)] bg-[var(--yak-color-hover)] p-3">
              <div className="grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)] gap-2">
                <Select<string>
                  size="small"
                  items={Object.fromEntries(prefixes.map((prefix) => [prefix, prefix]))}
                  value={customPrefix}
                  onValueChange={(next) => next && setCustomPrefix(next)}
                >
                  <SelectTrigger variant="outlined"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    {prefixes.map((prefix) => (
                      <SelectItem key={prefix} value={prefix}>
                        <SelectItemText>{prefix}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                <Input size="small" variant="outlined" value={customKey}
                  placeholder="参数名称（不含前缀）"
                  onChange={(event) => setCustomKey(event.target.value)} />
              </div>
              <div className="flex items-center gap-2">
                <Input size="small" variant="outlined" value={customValue} placeholder="参数值"
                  onChange={(event) => setCustomValue(event.target.value)} />
                <Button size="sm" variant="secondary" onClick={addCustomOption}>添加参数</Button>
              </div>
              {customError ? <div className="text-xs text-[var(--yak-color-danger)]">{customError}</div> : null}
              <div className="text-[11px] leading-5 text-[var(--yak-components-muted-text)]">
                仅支持当前连接器声明的参数前缀。账号、密码和 Token 请配置在数据源中，不要填写在这里。
              </div>
            </div>
          </div>
        </section>
      ) : null}
    </div>
  );
}

function OptionRow({
  endpoint,
  option,
  values,
  onChange,
  onReset,
}: {
  endpoint: Endpoint;
  option: DataSyncConnectorOption;
  values: Record<string, unknown>;
  onChange: ConnectorParameterEditorProps["onChange"];
  onReset: ConnectorParameterEditorProps["onReset"];
}) {
  const configured = Object.prototype.hasOwnProperty.call(values, option.key);
  const currentValue = configured ? values[option.key] : option.defaultValue;

  return (
    <div className="grid min-h-[48px] grid-cols-[200px_220px_minmax(0,1fr)] border-t border-[var(--yak-components-panel-border)] text-xs">
      <div className="flex items-center px-3">
        {option.required ? <span className="mr-1 text-[var(--yak-color-danger)]">*</span> : null}
        {option.label}
      </div>
      <div className="flex items-center border-l border-[var(--yak-components-panel-border)] px-3 py-2">
        <OptionInput option={option} value={currentValue}
          onChange={(next) => onChange(endpoint, option.key, next, option.defaultValue)}
          onReset={() => onReset(endpoint, option.key)} />
      </div>
      <div className="border-l border-[var(--yak-components-panel-border)] px-3 py-2 leading-5 text-[var(--yak-components-muted-text)]">
        <div>{option.description}</div>
        <div className="flex items-center gap-2">
          <span>默认值：{formatDefaultValue(option)}</span>
          {configured ? (
            <Button size="sm" variant="ghost"
              className="!h-auto !min-h-0 !px-0 !py-0 text-xs font-normal text-[var(--yak-color-primary)]"
              onClick={() => onReset(endpoint, option.key)}>恢复默认</Button>
          ) : null}
        </div>
      </div>
    </div>
  );
}

function formatDefaultValue(option: DataSyncConnectorOption): string {
  if (option.defaultValue === null || option.defaultValue === undefined) return "未设置（使用连接器默认值）";
  if (option.type === "BOOLEAN") return option.defaultValue ? "开启" : "关闭";
  return String(option.defaultValue) + (option.suffix ? ` ${option.suffix}` : "");
}

function OptionInput({
  option,
  value,
  onChange,
  onReset,
}: {
  option: DataSyncConnectorOption;
  value: unknown;
  onChange: (value: unknown) => void;
  onReset: () => void;
}) {
  if (option.type === "BOOLEAN") {
    const checked = value === true || value === "true";
    return (
      <div className="flex items-center gap-2">
        <Switch size="small" checked={checked} aria-label={option.label} onCheckedChange={onChange} />
        <span className="text-[var(--yak-components-muted-text)]">{checked ? "开启" : "关闭"}</span>
      </div>
    );
  }
  if (option.type === "INTEGER" || option.type === "DECIMAL") {
    return <NumberOptionInput option={option} value={value} onChange={onChange} onReset={onReset} />;
  }
  return <StringOptionInput option={option} value={value} onChange={onChange} onReset={onReset} />;
}

function NumberOptionInput({
  option,
  value,
  onChange,
  onReset,
}: {
  option: DataSyncConnectorOption;
  value: unknown;
  onChange: (value: unknown) => void;
  onReset: () => void;
}) {
  const displayValue = value === null || value === undefined ? "" : String(value);
  const [draft, setDraft] = useState(displayValue);
  const [error, setError] = useState("");

  useEffect(() => {
    setDraft(displayValue);
    setError("");
  }, [displayValue]);

  const commit = () => {
    const raw = draft.trim();
    if (!raw) {
      onReset();
      return;
    }
    const next = Number(raw);
    if (!Number.isFinite(next) || (option.type === "INTEGER" && !Number.isInteger(next))) {
      setError(option.type === "INTEGER" ? "请输入整数" : "请输入有效数字");
      return;
    }
    if (option.min != null && next < option.min) {
      setError(`不能小于 ${option.min}`);
      return;
    }
    if (option.max != null && next > option.max) {
      setError(`不能大于 ${option.max}`);
      return;
    }
    setError("");
    onChange(next);
  };

  return (
    <div className="w-full">
      <div className="flex items-center gap-2">
        <Input type="number" size="small" variant="outlined" value={draft}
          min={option.min ?? undefined} max={option.max ?? undefined}
          step={option.type === "INTEGER" ? 1 : "any"} aria-label={option.label}
          onChange={(event) => { setError(""); setDraft(event.target.value); }}
          onBlur={commit}
          onKeyDown={(event) => {
            if (event.key === "Enter") event.currentTarget.blur();
            if (event.key === "Escape") {
              setDraft(displayValue);
              setError("");
              event.currentTarget.blur();
            }
          }} />
        {option.suffix ? <span className="shrink-0 text-[var(--yak-components-muted-text)]">{option.suffix}</span> : null}
      </div>
      {error ? <div className="mt-1 text-[11px] text-[var(--yak-color-danger)]">{error}</div> : null}
    </div>
  );
}

function StringOptionInput({
  option,
  value,
  onChange,
  onReset,
}: {
  option: DataSyncConnectorOption;
  value: unknown;
  onChange: (value: unknown) => void;
  onReset: () => void;
}) {
  const displayValue = typeof value === "string" ? value : value == null ? "" : String(value);
  const [draft, setDraft] = useState(displayValue);
  useEffect(() => setDraft(displayValue), [displayValue]);

  const commit = () => {
    const next = draft.trim();
    if (!next) onReset();
    else onChange(next);
  };

  return (
    <Input size="small" variant="outlined" value={draft}
      placeholder={option.placeholder ?? undefined} aria-label={option.label}
      onChange={(event) => setDraft(event.target.value)}
      onBlur={commit}
      onKeyDown={(event) => {
        if (event.key === "Enter") event.currentTarget.blur();
        if (event.key === "Escape") {
          setDraft(displayValue);
          event.currentTarget.blur();
        }
      }} />
  );
}
