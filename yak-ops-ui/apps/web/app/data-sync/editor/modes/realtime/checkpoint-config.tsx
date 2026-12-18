import { Input } from "@yak-ops/yak-ui";

import { EngineParameterRow } from "../../advanced/engine-parameter-row";
export function CheckpointConfig({
  flinkConf,
  updateFlinkConfig,
}: {
  flinkConf: Record<string, unknown>;
  updateFlinkConfig: (key: string, value: unknown) => void;
}) {
  const checkpointInterval =
    typeof flinkConf["execution.checkpointing.interval"] === "string"
      ? flinkConf["execution.checkpointing.interval"]
      : "30s";
  const retainedValue = Number(flinkConf["execution.checkpointing.num-retained"] ?? 3);
  const retainedCheckpoints =
    Number.isInteger(retainedValue) && retainedValue >= 3 ? retainedValue : 3;
  const checkpointDirectory =
    typeof flinkConf["execution.checkpointing.dir"] === "string"
      ? flinkConf["execution.checkpointing.dir"]
      : "";
  return (
    <>
      <EngineParameterRow
        label="Checkpoint 间隔"
        description="周期性触发 Checkpoint，同时驱动 Sink 提交缓冲数据。"
        defaultValue="30s"
      >
        <Input
          size="small"
          variant="outlined"
          value={checkpointInterval}
          placeholder="例如 30s"
          onChange={(event) =>
            updateFlinkConfig("execution.checkpointing.interval", event.target.value)
          }
        />
      </EngineParameterRow>
      <EngineParameterRow
        label="保留 Checkpoint 数量"
        description="保留最近完成的恢复点，至少保留 3 个以满足平台恢复策略。"
        defaultValue="3"
      >
        <Input
          type="number"
          size="small"
          variant="outlined"
          min={3}
          max={100}
          step={1}
          value={retainedCheckpoints}
          onChange={(event) => {
            const next = Number(event.target.value);
            if (Number.isInteger(next) && next >= 3 && next <= 100) {
              updateFlinkConfig("execution.checkpointing.num-retained", next);
            }
          }}
        />
      </EngineParameterRow>
      <EngineParameterRow
        label="Checkpoint 目录"
        description="留空使用 Worker 本地默认目录；集群部署时建议配置所有执行节点可访问的共享目录。"
        defaultValue="Worker 本地默认目录"
      >
        <Input
          size="small"
          variant="outlined"
          value={checkpointDirectory}
          placeholder="例如 hdfs://namenode/yak/checkpoints"
          onChange={(event) =>
            updateFlinkConfig(
              "execution.checkpointing.dir",
              event.target.value.trim() ? event.target.value : undefined,
            )
          }
        />
      </EngineParameterRow>
      <EngineParameterRow
        label="Checkpoint 存储"
        description="为保证故障恢复能力，平台固定使用文件系统存储。"
        defaultValue="filesystem"
      >
        <span className="text-[var(--yak-components-muted-text)]">文件系统</span>
      </EngineParameterRow>
      <EngineParameterRow
        label="取消时保留"
        description="停止任务后保留 Checkpoint，供后续恢复使用。"
        defaultValue="RETAIN_ON_CANCELLATION"
      >
        <span className="text-[var(--yak-components-muted-text)]">保留恢复点</span>
      </EngineParameterRow>
    </>
  );
}
