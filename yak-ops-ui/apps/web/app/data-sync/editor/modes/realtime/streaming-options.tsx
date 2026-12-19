import type { SyncForm } from "@/service/data-sync/sync-form";
import { CheckpointConfig } from "./checkpoint-config";
import { RestartStrategy } from "./restart-strategy";

export function StreamingOptions({
  definition,
  onChange,
}: {
  definition: SyncForm;
  onChange: (mutate: (definition: SyncForm) => void) => void;
}) {
  const settings = definition.execution.settings ?? {};
  const updateSettings = (key: string, value: unknown) => {
    onChange(({ execution }) => {
      execution.settings ??= {};
      if (value === undefined) delete execution.settings[key];
      else execution.settings[key] = value;
    });
  };
  return (
    <>
      <CheckpointConfig settings={settings} updateSettings={updateSettings} />
      <RestartStrategy settings={settings} updateSettings={updateSettings} />
    </>
  );
}
