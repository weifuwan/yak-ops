import {
  Button,
  Select,
  SelectContent,
  SelectFooter,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectSearch,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { RefreshCw } from "lucide-react";
import { useMemo, useState, type ReactNode } from "react";

export interface DataSyncSearchableSelectOption {
  value: string;
  label: string;
  searchText?: string;
  status?: string;
  statusTone?: "success" | "warning" | "muted";
  icon?: ReactNode;
}

interface DataSyncSearchableSelectProps {
  value: string | null;
  options: DataSyncSearchableSelectOption[];
  placeholder: string;
  ariaLabel?: string;
  searchPlaceholder?: string;
  emptyText?: string;
  triggerClassName?: string;
  showStatusInValue?: boolean;
  disabled?: boolean;
  refreshing?: boolean;
  footer?: ReactNode;
  onRefresh?: () => void | Promise<void>;
  onSearchChange?: (value: string) => void;
  onValueChange: (value: string) => void;
}

export function DataSyncSearchableSelect({
  value,
  options,
  placeholder,
  ariaLabel,
  searchPlaceholder = "请输入关键字",
  emptyText = "暂无选项",
  triggerClassName,
  showStatusInValue = true,
  disabled = false,
  refreshing = false,
  footer,
  onRefresh,
  onSearchChange,
  onValueChange,
}: DataSyncSearchableSelectProps) {
  const [keyword, setKeyword] = useState("");
  const items = useMemo(
    () => Object.fromEntries(options.map((option) => [option.value, showStatusInValue ? [option.label, option.status].filter(Boolean).join(" ") : option.label])),
    [options, showStatusInValue],
  );
  const selectedOption = options.find((option) => option.value === value);
  const filteredOptions = useMemo(() => {
    const normalizedKeyword = keyword.trim().toLocaleLowerCase();
    if (!normalizedKeyword) return options;
    return options.filter((option) =>
      [option.label, option.searchText]
        .filter(Boolean)
        .join(" ")
        .toLocaleLowerCase()
        .includes(normalizedKeyword),
    );
  }, [keyword, options]);

  return (
    <Select
      size="small"
      items={items}
      value={value}
      disabled={disabled}
      onOpenChange={(open) => {
        if (!open) {
          setKeyword("");
          onSearchChange?.("");
        }
      }}
      onValueChange={(nextValue) => {
        if (nextValue) onValueChange(String(nextValue));
      }}
    >
      <SelectTrigger variant="outlined" aria-label={ariaLabel} className={triggerClassName}>
        <span className="flex min-w-0 items-center gap-2">
          {selectedOption?.icon ? (
            <span className="flex size-4 shrink-0 items-center justify-center">
              {selectedOption.icon}
            </span>
          ) : null}
          <SelectValue placeholder={placeholder} />
        </span>
      </SelectTrigger>
      <SelectContent
        header={
          <SelectSearch
            value={keyword}
            placeholder={searchPlaceholder}
            onChange={(event) => {
              const nextKeyword = event.target.value;
              setKeyword(nextKeyword);
              onSearchChange?.(nextKeyword);
            }}
            extra={
              onRefresh ? (
                <Button variant="secondary"
                  size="sm"
                  aria-label="刷新选项"
                  title="刷新"
                  className="w-8 px-0"
                  onClick={() => void onRefresh()}
                >
                  <RefreshCw
                    size={16}
                    className={refreshing ? "animate-spin motion-reduce:animate-none" : undefined}
                  />
                </Button>
              ) : undefined
            }
          />
        }
        emptyContent={filteredOptions.length === 0 ? emptyText : undefined}
        footer={footer ? <SelectFooter>{footer}</SelectFooter> : undefined}
      >
        {filteredOptions.map((option) => (
          <SelectItem key={option.value} value={option.value}>
            {option.icon ? (
              <span className="flex size-4 shrink-0 items-center justify-center">
                {option.icon}
              </span>
            ) : null}
            <span className="inline-flex min-w-0 items-center gap-2">
              <SelectItemText>{option.label}</SelectItemText>
              {option.status ? (
                <span
                  className={[
                    "shrink-0 text-xs",
                    option.statusTone === "success"
                      ? "text-emerald-600"
                      : option.statusTone === "warning"
                        ? "text-amber-600"
                        : "text-[var(--yak-components-muted-text)]",
                  ].join(" ")}
                >
                  {option.status}
                </span>
              ) : null}
            </span>
            <SelectItemIndicator />
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

export default DataSyncSearchableSelect;
