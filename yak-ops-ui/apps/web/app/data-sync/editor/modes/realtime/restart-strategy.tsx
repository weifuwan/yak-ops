import { Input } from "@yak-ops/yak-ui";

import { EngineParameterRow } from "../../advanced/engine-parameter-row";
export function RestartStrategy({
  flinkConf,
  updateFlinkConfig,
}: {
  flinkConf: Record<string, unknown>;
  updateFlinkConfig: (key: string, value: unknown) => void;
}) {
  const restartAttemptsValue = Number(flinkConf["restart-strategy.fixed-delay.attempts"] ?? 3);
  const restartAttempts =
    Number.isInteger(restartAttemptsValue) &&
    restartAttemptsValue >= 0 &&
    restartAttemptsValue <= 100
      ? restartAttemptsValue
      : 3;
  const restartDelay =
    typeof flinkConf["restart-strategy.fixed-delay.delay"] === "string"
      ? flinkConf["restart-strategy.fixed-delay.delay"]
      : "10s";

  return (
    <>
      <EngineParameterRow
        label="最大重启次数"
        description="作业发生异常后，Flink 自动重启的最大次数，不包含首次运行；设为 0 时不自动重启。达到上限后任务失败。"
        defaultValue="3"
      >
        <Input
          type="number"
          size="small"
          variant="outlined"
          min={0}
          max={100}
          step={1}
          value={restartAttempts}
          onChange={(event) => {
            const raw = event.target.value.trim();
            if (!raw) return;
            const next = Number(raw);
            if (Number.isInteger(next) && next >= 0 && next <= 100) {
              updateFlinkConfig("restart-strategy.fixed-delay.attempts", next);
            }
          }}
        />
      </EngineParameterRow>
      <EngineParameterRow
        label="重启间隔"
        description="两次自动重启之间的等待时间。"
        defaultValue="10s"
      >
        <Input
          size="small"
          variant="outlined"
          value={restartDelay}
          placeholder="例如 10s"
          onChange={(event) =>
            updateFlinkConfig(
              "restart-strategy.fixed-delay.delay",
              event.target.value.trim() ? event.target.value : undefined,
            )
          }
        />
      </EngineParameterRow>
    </>
  );
}
