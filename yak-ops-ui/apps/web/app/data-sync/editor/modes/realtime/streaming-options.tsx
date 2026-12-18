import { type PipelineDefinition } from "@/service/data-sync/native-pipeline";

import { CheckpointConfig } from "./checkpoint-config";
import { RestartStrategy } from "./restart-strategy";
export function StreamingOptions({
  definition,
  onChange,
}: {
  definition: PipelineDefinition;
  onChange: (mutate: (definition: PipelineDefinition) => void) => void;
}) {
  const configuredFlinkConf = definition.pipeline["flink-conf"];
  const flinkConf =
    configuredFlinkConf &&
    typeof configuredFlinkConf === "object" &&
    !Array.isArray(configuredFlinkConf)
      ? (configuredFlinkConf as Record<string, unknown>)
      : {};
  const updateFlinkConfig = (key: string, value: unknown) => {
    onChange((nextDefinition) => {
      const configured = nextDefinition.pipeline["flink-conf"];
      const nextFlinkConf =
        configured && typeof configured === "object" && !Array.isArray(configured)
          ? { ...(configured as Record<string, unknown>) }
          : {};

      if (value === undefined) {
        delete nextFlinkConf[key];
      } else {
        nextFlinkConf[key] = value;
      }

      nextDefinition.pipeline["flink-conf"] = nextFlinkConf;
    });
  };

  return (
    <>
      <CheckpointConfig flinkConf={flinkConf} updateFlinkConfig={updateFlinkConfig} />
      <RestartStrategy flinkConf={flinkConf} updateFlinkConfig={updateFlinkConfig} />
    </>
  );
}
