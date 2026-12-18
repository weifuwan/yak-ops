import { type ReactNode } from "react";
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";
import { CircleHelp } from "lucide-react";
import { SCHEMA_CHANGE_BEHAVIORS, SCHEMA_CHANGE_EVENTS } from "@/service/data-sync/native-pipeline";
import {
  type DataSyncSchemaChangeBehavior,
  type DataSyncSchemaChangeEvent,
} from "@/service/data-sync";

const BEHAVIOR_LABELS: Record<DataSyncSchemaChangeBehavior, string> = {
  evolve: "严格同步",
  try_evolve: "尝试同步",
  lenient: "安全演进",
  ignore: "忽略变更",
  exception: "遇变更失败",
};

const EVENT_LABELS: Record<DataSyncSchemaChangeEvent, string> = {
  "create.table": "新建表",
  "drop.table": "删除表",
  "add.column": "新增列",
  "drop.column": "删除列",
  "rename.column": "重命名列",
  "alter.column.type": "修改列类型",
  "truncate.table": "清空表",
  "alter.table.comment": "修改表注释",
};

export function SchemaChangeConfig({
  behavior,
  excluded,
  onBehaviorChange,
  onEventChange,
}: {
  behavior: DataSyncSchemaChangeBehavior;
  excluded: DataSyncSchemaChangeEvent[];
  onBehaviorChange: (behavior: DataSyncSchemaChangeBehavior) => void;
  onEventChange: (event: DataSyncSchemaChangeEvent, ignored: boolean) => void;
}) {
  return (
    <div className="space-y-3 pt-4">
      <div className="flex justify-end">
        <Popover>
          <PopoverTrigger
            type="button"
            openOnHover
            delay={120}
            closeDelay={120}
            className="flex items-center gap-1 border-0 bg-transparent p-0 text-xs text-[var(--yak-color-primary)] outline-none"
          >
            <span>处理策略说明</span>

            <CircleHelp size={14} aria-hidden="true" />
          </PopoverTrigger>

          <PopoverContent
            side="bottom"
            align="end"
            className="w-[340px] max-w-[calc(100vw-2rem)] rounded-md p-4 text-xs leading-5"
          >
            <div className="space-y-1">
              <p>
                <strong>严格同步：</strong>
                同步结构变更，失败时任务失败。
              </p>

              <p>
                <strong>尝试同步：</strong>
                尝试将结构变更应用到目标端；若应用失败，任务继续运行。
              </p>

              <p>
                <strong>安全演进：</strong>
                优先以安全方式处理结构变化。
              </p>

              <p>
                <strong>忽略变更：</strong>
                不向目标端同步结构变更。
              </p>

              <p>
                <strong>遇变更失败：</strong>
                检测到结构变更后任务失败。
              </p>
            </div>
          </PopoverContent>
        </Popover>
      </div>

      <ConfigRow label="处理策略">
        <Select<DataSyncSchemaChangeBehavior>
          size="small"
          items={Object.fromEntries(
            SCHEMA_CHANGE_BEHAVIORS.map((item) => [item, BEHAVIOR_LABELS[item]]),
          )}
          value={behavior}
          onValueChange={(next) => {
            if (next) {
              onBehaviorChange(next);
            }
          }}
        >
          <SelectTrigger variant="outlined">
            <SelectValue />
          </SelectTrigger>

          <SelectContent>
            {SCHEMA_CHANGE_BEHAVIORS.map((item) => (
              <SelectItem key={item} value={item}>
                <SelectItemText>{BEHAVIOR_LABELS[item]}</SelectItemText>

                <SelectItemIndicator />
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </ConfigRow>

      <div className="h-px bg-[var(--yak-components-panel-border)]" />

      {SCHEMA_CHANGE_EVENTS.map((event) => {
        const ignored = excluded.includes(event);

        return (
          <ConfigRow key={event} label={EVENT_LABELS[event]} required>
            <Select<"normal" | "ignore">
              size="small"
              items={{
                normal: "正常处理",
                ignore: "忽略",
              }}
              value={ignored ? "ignore" : "normal"}
              onValueChange={(next) => {
                if (next) {
                  onEventChange(event, next === "ignore");
                }
              }}
            >
              <SelectTrigger variant="outlined">
                <SelectValue />
              </SelectTrigger>

              <SelectContent>
                <SelectItem value="normal">
                  <SelectItemText>正常处理</SelectItemText>

                  <SelectItemIndicator />
                </SelectItem>

                <SelectItem value="ignore">
                  <SelectItemText>忽略</SelectItemText>

                  <SelectItemIndicator />
                </SelectItem>
              </SelectContent>
            </Select>
          </ConfigRow>
        );
      })}
    </div>
  );
}

function ConfigRow({
  label,
  required = false,
  children,
}: {
  label: string;
  required?: boolean;
  children: ReactNode;
}) {
  return (
    <div className="grid grid-cols-[120px_minmax(0,1fr)] items-center gap-4">
      <div className="flex items-center justify-end text-sm">
        {required ? <span className="mr-1 text-[var(--yak-color-danger)]">*</span> : null}

        <span>{label}：</span>
      </div>

      <div className="min-w-0">{children}</div>
    </div>
  );
}
