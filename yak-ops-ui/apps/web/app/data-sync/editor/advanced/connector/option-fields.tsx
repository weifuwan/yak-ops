import { useEffect, useState } from "react";
import { Input, Switch } from "@yak-ops/yak-ui";

import { type DataSyncConnectorOption } from "@/service/data-sync";

interface ConnectorFieldProps {
  option: DataSyncConnectorOption;
  value: unknown;
  onChange: (value: unknown) => void;
  onReset: () => void;
}

export function OptionInput({ option, value, onChange, onReset }: ConnectorFieldProps) {
  if (option.type === "BOOLEAN") {
    const checked = value === true || value === "true";
    return (
      <div className="flex items-center gap-2">
        <Switch
          size="small"
          checked={checked}
          aria-label={option.label}
          onCheckedChange={onChange}
        />
        <span className="text-[var(--yak-components-muted-text)]">{checked ? "开启" : "关闭"}</span>
      </div>
    );
  }
  if (option.type === "INTEGER" || option.type === "DECIMAL") {
    return (
      <NumberOptionInput option={option} value={value} onChange={onChange} onReset={onReset} />
    );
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
        <Input
          type="number"
          size="small"
          variant="outlined"
          value={draft}
          min={option.min ?? undefined}
          max={option.max ?? undefined}
          step={option.type === "INTEGER" ? 1 : "any"}
          aria-label={option.label}
          onChange={(event) => {
            setError("");
            setDraft(event.target.value);
          }}
          onBlur={commit}
          onKeyDown={(event) => {
            if (event.key === "Enter") event.currentTarget.blur();
            if (event.key === "Escape") {
              setDraft(displayValue);
              setError("");
              event.currentTarget.blur();
            }
          }}
        />
        {option.suffix ? (
          <span className="shrink-0 text-[var(--yak-components-muted-text)]">{option.suffix}</span>
        ) : null}
      </div>
      {error ? (
        <div className="mt-1 text-[11px] text-[var(--yak-color-danger)]">{error}</div>
      ) : null}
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
    <Input
      size="small"
      variant="outlined"
      value={draft}
      placeholder={option.placeholder ?? undefined}
      aria-label={option.label}
      onChange={(event) => setDraft(event.target.value)}
      onBlur={commit}
      onKeyDown={(event) => {
        if (event.key === "Enter") event.currentTarget.blur();
        if (event.key === "Escape") {
          setDraft(displayValue);
          event.currentTarget.blur();
        }
      }}
    />
  );
}
