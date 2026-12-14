import { useState } from "react";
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

import type { FieldOption, FieldOptionStatus } from "./field-grid-types";

export function FieldGridSelect({
  value,
  options,
  placeholder,
  searchable = false,
  clearable = false,
  status,
  onChange,
}: {
  value: string;
  options: FieldOption[];
  placeholder: string;
  searchable?: boolean;
  clearable?: boolean;
  status?: FieldOptionStatus;
  onChange: (value: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const [keyword, setKeyword] = useState("");
  const query = keyword.trim().toLocaleLowerCase();
  const visibleOptions = query
    ? options.filter((option) =>
        [option.label, option.searchText, option.value].filter(Boolean).join(" ").toLocaleLowerCase().includes(query),
      )
    : options;
  const selected = options.find((option) => option.value === value);
  const emptyContent = visibleOptions.length > 0 ? undefined
    : status?.error ? "选项加载失败"
    : status?.loading ? "正在加载选项..."
    : query ? "没有匹配的选项" : "暂无可选项";

  const changeOpen = (nextOpen: boolean) => {
    setOpen(nextOpen);
    if (!nextOpen) setKeyword("");
  };

  return (
    <Select<string>
      size="small"
      items={Object.fromEntries(options.map((option) => [option.value, option.label]))}
      value={value || null}
      open={open}
      onOpenChange={changeOpen}
      onValueChange={(nextValue) => {
        if (nextValue != null) onChange(nextValue);
      }}
    >
      <SelectTrigger
        variant="outlined"
        aria-label={placeholder}
        className="!h-[27px] min-w-0 w-full !rounded-none !border-0 !bg-transparent !px-2 !text-xs !shadow-none focus-visible:!ring-0"
      >
        <SelectValue placeholder={placeholder}>
          {() => selected?.label || value || placeholder}
        </SelectValue>
      </SelectTrigger>
      <SelectContent
        header={searchable ? (
          <SelectSearch
            value={keyword}
            placeholder="搜索选项"
            aria-label="搜索选项"
            onChange={(event) => setKeyword(event.target.value)}
          />
        ) : undefined}
        emptyContent={emptyContent}
        footer={clearable && value ? (
          <SelectFooter>
            <Button size="sm" variant="ghost" className="w-full" onClick={() => {
              onChange("");
              changeOpen(false);
            }}>取消关联</Button>
          </SelectFooter>
        ) : undefined}
      >
        {visibleOptions.map((option) => (
          <SelectItem key={option.value} value={option.value}>
            <SelectItemText>{option.label}</SelectItemText>
            <SelectItemIndicator />
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

export default FieldGridSelect;
