import type { SyncEngineDefaults } from "@/service/data-sync/contract.generated";
import type { SyncForm } from "@/service/data-sync/sync-form";
import { CheckpointConfig } from "./checkpoint-config";
import { RestartStrategy } from "./restart-strategy";

export function StreamingOptions({
  defaults,
  definition,
  onChange,
}: {
  defaults: SyncEngineDefaults;
  definition: SyncForm;
  onChange: (mutate: (definition: SyncForm) => void) => void;
}) {
  const settings = definition.execution.settings ?? {};
  const updateSettings = (key: string, value: unknown) => {
    onChange(({ execution }) => {
      const options: Record<string, unknown> = (execution.settings ??= {});
      if (value === undefined) delete options[key];
      else options[key] = value;
    });
  };
  return (
    <>
      <CheckpointConfig defaults={defaults} settings={settings} updateSettings={updateSettings} />
      <RestartStrategy defaults={defaults} settings={settings} updateSettings={updateSettings} />
    </>
  );
}
