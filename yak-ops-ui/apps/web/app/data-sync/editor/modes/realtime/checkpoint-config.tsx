import type { SyncEngineDefaults } from "@/service/data-sync/contract.generated";
import { Input } from "@yak-ops/yak-ui";

import { EngineParameterRow } from "../../advanced/engine-parameter-row";
export function CheckpointConfig({
  defaults,
  settings,
  updateSettings,
}: {
  defaults: SyncEngineDefaults;
  settings: Record<string, unknown>;
  updateSettings: (key: string, value: unknown) => void;
}) {
  const checkpointInterval = String(settings.checkpointInterval ?? defaults.checkpointInterval);
  const retainedCheckpoints = Number(settings.retainedCheckpoints ?? defaults.retainedCheckpoints);
  const checkpointDirectory = String(settings.checkpointDirectory ?? "");
  return (
    <>
      <EngineParameterRow
        label="Checkpoint 间隔"
        description="周期性触发 Checkpoint，同时驱动 Sink 提交缓冲数据。"
        defaultValue={defaults.checkpointInterval}
      >
        <Input
          size="small"
          variant="outlined"
          value={checkpointInterval}
          placeholder="例如 30s"
          onChange={(event) => updateSettings("checkpointInterval", event.target.value)}
        />
      </EngineParameterRow>
      <EngineParameterRow
        label="保留 Checkpoint 数量"
        description="保留最近完成的恢复点，用于故障恢复。"
        defaultValue={String(defaults.retainedCheckpoints)}
      >
        <Input
          type="number"
          size="small"
          variant="outlined"
          min={defaults.retainedCheckpoints}
          step={1}
          value={retainedCheckpoints}
          onChange={(event) => {
            const next = Number(event.target.value);
            if (Number.isInteger(next)) {
              updateSettings("retainedCheckpoints", next);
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
            updateSettings(
              "checkpointDirectory",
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
