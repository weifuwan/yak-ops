import type { SyncEngineDefaults } from "@/service/data-sync/contract.generated";
import { Input } from "@yak-ops/yak-ui";
import { type SyncForm } from "@/service/data-sync/sync-form";

import { EngineParameterRow } from "./engine-parameter-row";
import { StreamingOptions } from "../modes/realtime/streaming-options";
export function EngineConfig({
  defaults,
  definition,
  onChange,
}: {
  defaults: SyncEngineDefaults;
  definition: SyncForm;
  onChange: (mutate: (definition: SyncForm) => void) => void;
}) {
  const streaming = definition.mode === "REALTIME" && definition.strategy !== "FULL";
  const parallelism = definition.execution.parallelism ?? defaults.parallelism;
  const timeZone = definition.execution.timeZone ?? "";

  return (
    <div className="pt-4">
      <div className="overflow-hidden border border-[var(--yak-components-panel-border)]">
        <div className="grid grid-cols-[200px_220px_minmax(0,1fr)] bg-[var(--yak-color-hover)] text-xs font-medium text-[var(--yak-components-field-label)]">
          <div className="px-3 py-2">参数名称</div>

          <div className="border-l border-[var(--yak-components-panel-border)] px-3 py-2">
            参数值
          </div>

          <div className="border-l border-[var(--yak-components-panel-border)] px-3 py-2">
            参数说明
          </div>
        </div>

        <EngineParameterRow
          label="并行度"
          description="任务运行的默认并行度。"
          defaultValue={String(defaults.parallelism)}
        >
          <Input
            type="number"
            size="small"
            variant="outlined"
            min={1}
            max={defaults.maxParallelism}
            step={1}
            value={parallelism}
            onChange={(event) => {
              const next = Number(event.target.value);

              if (!Number.isInteger(next)) {
                return;
              }

              onChange((nextDefinition) => {
                if (next === defaults.parallelism) {
                  delete nextDefinition.execution.parallelism;
                } else {
                  nextDefinition.execution.parallelism = next;
                }
              });
            }}
          />
        </EngineParameterRow>

        <EngineParameterRow
          label="运行时区"
          description="时间字段使用的运行时区。"
          defaultValue="系统默认"
        >
          <Input
            size="small"
            variant="outlined"
            value={timeZone}
            placeholder="例如 Asia/Shanghai"
            onChange={(event) => {
              const next = event.target.value;

              onChange((nextDefinition) => {
                if (next.trim()) {
                  nextDefinition.execution.timeZone = next;
                } else {
                  delete nextDefinition.execution.timeZone;
                }
              });
            }}
          />
        </EngineParameterRow>

        {streaming ? (
          <StreamingOptions defaults={defaults} definition={definition} onChange={onChange} />
        ) : null}
      </div>
    </div>
  );
}
