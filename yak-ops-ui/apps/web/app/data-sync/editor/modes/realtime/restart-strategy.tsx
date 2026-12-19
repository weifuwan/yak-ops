import type { SyncEngineDefaults } from "@/service/data-sync/contract.generated";
import { Input } from "@yak-ops/yak-ui";

import { EngineParameterRow } from "../../advanced/engine-parameter-row";
export function RestartStrategy({
  defaults,
  settings,
  updateSettings,
}: {
  defaults: SyncEngineDefaults;
  settings: Record<string, unknown>;
  updateSettings: (key: string, value: unknown) => void;
}) {
  const restartAttempts = Number(settings.restartAttempts ?? defaults.restartAttempts);
  const restartDelay = String(settings.restartDelay ?? defaults.restartDelay);
  return (
    <>
      <EngineParameterRow
        label="最大重启次数"
        description="作业发生异常后，Flink 自动重启的最大次数，不包含首次运行；设为 0 时不自动重启。达到上限后任务失败。"
        defaultValue={String(defaults.restartAttempts)}
      >
        <Input
          type="number"
          size="small"
          variant="outlined"
          min={0}
          max={defaults.maxRestartAttempts}
          step={1}
          value={restartAttempts}
          onChange={(event) => {
            const raw = event.target.value.trim();
            if (!raw) return;
            const next = Number(raw);
            if (Number.isInteger(next)) {
              updateSettings("restartAttempts", next);
            }
          }}
        />
      </EngineParameterRow>
      <EngineParameterRow
        label="重启间隔"
        description="两次自动重启之间的等待时间。"
        defaultValue={defaults.restartDelay}
      >
        <Input
          size="small"
          variant="outlined"
          value={restartDelay}
          placeholder="例如 10s"
          onChange={(event) =>
            updateSettings(
              "restartDelay",
              event.target.value.trim() ? event.target.value : undefined,
            )
          }
        />
      </EngineParameterRow>
    </>
  );
}
