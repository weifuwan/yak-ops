import {
  Combobox,
  ComboboxChip,
  ComboboxChipRemove,
  ComboboxChips,
  ComboboxContent,
  ComboboxInput,
  ComboboxInputGroup,
  ComboboxItem,
  ComboboxItemIndicator,
  ComboboxValue,
} from "@yak-ops/yak-ui";
import { X } from "lucide-react";
import { useState } from "react";

export function FieldMultiSelect({
  ariaLabel,
  value,
  options,
  placeholder,
  disabled,
  onChange,
}: {
  ariaLabel: string;
  value: string[];
  options: string[];
  placeholder?: string;
  disabled?: boolean;
  onChange: (value: string[]) => void;
}) {
  const [inputValue, setInputValue] = useState("");
  return (
    <Combobox<string, true>
      multiple
      size="small"
      items={options}
      value={value}
      inputValue={inputValue}
      disabled={disabled}
      onInputValueChange={(next) => setInputValue(next)}
      onValueChange={(next) => onChange(Array.isArray(next) ? next : [])}
      onOpenChange={(open, eventDetails) => {
        if (!open && eventDetails.reason === "item-press") {
          eventDetails.cancel();
        }
      }}
    >
      <ComboboxInputGroup className="min-h-7 w-full rounded-[var(--yak-radius-control-small)] border border-[var(--yak-components-input-border)] bg-[var(--yak-components-input-bg-focus)] px-2 transition-[border-color,background-color] duration-150 focus-within:border-[var(--yak-components-input-border-focus)] focus-within:bg-[var(--yak-components-input-bg-focus)] data-disabled:cursor-not-allowed data-disabled:bg-[var(--yak-components-input-bg-disabled)]">
        <ComboboxValue>
          {(selectedValues: string[]) => (
            <ComboboxChips
              aria-label={selectedValues.length > 0 ? `${ariaLabel}已选` : undefined}
              className="flex min-w-0 flex-1 flex-wrap items-center gap-1 py-0.5"
            >
              {selectedValues.map((item) => (
                <ComboboxChip
                  key={item}
                  aria-label={item}
                  aria-description="按 Backspace 或 Delete 可移除"
                  className="inline-flex max-w-[calc(100%-8px)] items-center gap-0.5 rounded-[4px] bg-[var(--yak-color-hover)] px-1.5 py-0.5 text-[11px] leading-4 text-[var(--yak-components-panel-text)]"
                >
                  <span className="min-w-0 truncate">{item}</span>
                  <ComboboxChipRemove
                    aria-label={`移除 ${item}`}
                    className="flex size-3.5 shrink-0 items-center justify-center rounded-[3px] text-[var(--yak-components-muted-text)] hover:bg-black/5 hover:text-[var(--yak-components-panel-text)]"
                  >
                    <X size={11} strokeWidth={1.8} />
                  </ComboboxChipRemove>
                </ComboboxChip>
              ))}
              <ComboboxInput
                variant="outlined"
                aria-label={ariaLabel}
                aria-description={
                  selectedValues.length > 0
                    ? `已选择 ${selectedValues.length} 项，可使用 Backspace 或 Delete 移除`
                    : undefined
                }
                placeholder={selectedValues.length > 0 ? "" : placeholder}
                className="min-w-[72px] flex-1 border-0! bg-transparent! px-0! shadow-none! focus:bg-transparent! focus:shadow-none!"
                onKeyDown={(event) => {
                  if (event.key !== "Enter") return;
                  const candidate = inputValue.trim();
                  if (!candidate) return;
                  const query = candidate.toLowerCase();
                  if (options.some((option) => option.toLowerCase().includes(query))) return;
                  event.preventDefault();
                  if (!selectedValues.includes(candidate)) {
                    onChange([...selectedValues, candidate]);
                  }
                  setInputValue("");
                }}
              />
            </ComboboxChips>
          )}
        </ComboboxValue>
      </ComboboxInputGroup>
      <ComboboxContent emptyText="没有匹配的响应字段，输入字段名后按回车添加">
        {(item: string) => (
          <ComboboxItem key={item} value={item}>
            <span className="min-w-0 flex-1 truncate">{item}</span>
            <ComboboxItemIndicator />
          </ComboboxItem>
        )}
      </ComboboxContent>
    </Combobox>
  );
}
