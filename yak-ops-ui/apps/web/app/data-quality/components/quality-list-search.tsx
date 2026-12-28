import {
  Button,
  Checkbox,
  Input,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { RotateCcw, Search } from "lucide-react";
import { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";

type SearchPatch = Record<string, string | number | boolean | undefined | null>;
export const PAGE_SIZE = 20;

export function useQualityListSearch() {
  const [search, setSearch] = useSearchParams();
  const page = Number(search.get("page"));
  const pageNo = Number.isSafeInteger(page) && page > 0 ? page : 1;
  const source = Number(search.get("datasourceId"));
  const datasourceId = Number.isSafeInteger(source) && source > 0 ? source : undefined;
  const updateSearch = useCallback(
    (patch: SearchPatch) => {
      setSearch(
        (current) => {
          const next = new URLSearchParams(current);
          for (const [key, value] of Object.entries(patch)) {
            if (value == null || value === "" || value === false || (key === "page" && value === 1))
              next.delete(key);
            else next.set(key, String(value));
          }
          if (!("page" in patch)) next.delete("page");
          return next;
        },
        { replace: true },
      );
    },
    [setSearch],
  );
  return { search, setSearch, updateSearch, pageNo, datasourceId };
}

export function useQualityPagination(total: number | undefined, pageSize = PAGE_SIZE) {
  const { pageNo, updateSearch } = useQualityListSearch();
  useEffect(() => {
    if (total == null) return;
    const last = Math.max(1, Math.ceil(total / pageSize));
    if (pageNo > last) updateSearch({ page: last });
  }, [pageNo, pageSize, total, updateSearch]);
  return {
    current: pageNo,
    pageSize,
    total: total ?? 0,
    renderTotal: (count: number) => `共 ${count} 条`,
    onChange: (page: number, size = pageSize) =>
      updateSearch(
        size === pageSize ? { page } : { page: 1, pageSize: size === PAGE_SIZE ? null : size },
      ),
  };
}

export function QualitySearch({
  name,
  placeholder,
  className = "w-48",
}: {
  name: string;
  placeholder: string;
  className?: string;
}) {
  const { search, updateSearch } = useQualityListSearch();
  const value = search.get(name) ?? "";
  const [draft, setDraft] = useState(value);
  useEffect(() => setDraft(value), [value]);
  const submit = (input: string) => {
    if (value !== input.trim()) updateSearch({ [name]: input.trim() });
  };
  return (
    <div className={`relative max-w-full ${className}`}>
      <Search
        size={13}
        className="pointer-events-none absolute top-1/2 left-2 z-10 -translate-y-1/2 text-[var(--yak-components-muted-text)]"
      />
      <Input
        type="search"
        size="small"
        variant="outlined"
        className="pl-7"
        placeholder={placeholder}
        aria-label={placeholder}
        value={draft}
        onKeyDown={(event) => {
          if (event.key === "Enter" && !event.nativeEvent.isComposing)
            submit(event.currentTarget.value);
        }}
        onBlur={(event) => submit(event.currentTarget.value)}
        onChange={(event) => {
          setDraft(event.target.value);
          if (!event.target.value) submit("");
        }}
      />
    </div>
  );
}

export function QualitySelect({
  label,
  options,
  value,
  onChange,
  className = "w-36",
}: {
  label: string;
  options: ReadonlyArray<readonly [string, string]>;
  value: string;
  onChange: (value: string) => void;
  className?: string;
}) {
  return (
    <div className={className}>
      <Select<string>
        size="small"
        items={Object.fromEntries(options)}
        value={value}
        onValueChange={(next) => {
          if (next != null) onChange(next);
        }}
      >
        <SelectTrigger variant="outlined" aria-label={label}>
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          {options.map(([key, text]) => (
            <SelectItem key={key} value={key}>
              <SelectItemText>{text}</SelectItemText>
              <SelectItemIndicator />
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}

export function QualityFilter({
  name,
  label,
  options,
  className,
}: {
  name: string;
  label: string;
  options: ReadonlyArray<readonly [string, string]>;
  className?: string;
}) {
  const { search, updateSearch } = useQualityListSearch();
  return (
    <QualitySelect
      label={label}
      className={className}
      options={[["ALL", label], ...options]}
      value={search.get(name) || "ALL"}
      onChange={(value) => updateSearch({ [name]: value === "ALL" ? undefined : value })}
    />
  );
}

export function QualityToggle({ name, label }: { name: string; label: string }) {
  const { search, updateSearch } = useQualityListSearch();
  return (
    <label className="inline-flex h-7 cursor-pointer items-center gap-1.5 whitespace-nowrap text-xs">
      <Checkbox
        aria-label={label}
        checked={search.get(name) === "true"}
        onCheckedChange={(checked) => updateSearch({ [name]: checked })}
      />
      {label}
    </label>
  );
}

export function ResetFilters() {
  const { search, setSearch } = useQualityListSearch();
  return (
    <Button
      variant="ghost"
      size="sm"
      onClick={() => {
        const next = new URLSearchParams();
        for (const key of ["view", "intent"]) {
          const value = search.get(key);
          if (value) next.set(key, value);
        }
        setSearch(next, { replace: true });
      }}
    >
      <RotateCcw size={12} />
      重置
    </Button>
  );
}
