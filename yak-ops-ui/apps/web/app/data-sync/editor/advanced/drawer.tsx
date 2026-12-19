import { useConnectors } from "../connectors/use-connectors";
import { useEffect, useState } from "react";
import { Button, Tabs, TabsList, TabsPanel, TabsTab } from "@yak-ops/yak-ui";
import { SCHEMA_CHANGE_EVENTS, type SyncForm } from "@/service/data-sync/sync-form";
import {
  type DataSyncSchemaChangeBehavior,
  type DataSyncSchemaChangeEvent,
} from "@/service/data-sync";
import { EditorDrawer } from "../layout/editor-drawer";

import { AdvancedParameters } from "./connector-options";
import { SchemaChangeConfig } from "./schema-evolution";
import { EngineConfig } from "./engine-options";
type MainTab = "parameters" | "ddl" | "engine";
type EndpointTab = "source" | "sink";
type Endpoint = "source" | "sink";

const MAIN_TAB_CLASS = [
  "relative -mb-px -ml-px first:!ml-0",
  "!inline-flex !h-8 !items-center !justify-center",
  "!rounded-t-[2px]",
  "!border !border-[var(--yak-components-control-border)]",
  "!bg-white !px-4 !py-0",
  "!text-xs !font-normal",
  "!text-[var(--yak-components-tab-text)]",
  "hover:!text-[var(--yak-components-tab-text-hover)]",
  "data-active:!z-10",
  "data-active:!border-b-white",
  "data-active:!font-medium",
  "data-active:!text-[var(--yak-color-primary)]",
  "after:!hidden",
  "before:absolute before:inset-x-0 before:-top-px",
  "before:h-0.5 before:bg-transparent before:content-['']",
  "data-active:before:bg-[var(--yak-color-primary)]",
].join(" ");

export function AdvancedConfigDrawer({
  schemaEvolution,
  value,
  open,
  onApply,
  onClose,
  onClosed,
  onDirtyChange,
  sourceDbType,
  sinkDbType,
}: {
  schemaEvolution: boolean;
  value: SyncForm;
  sourceDbType: string;
  sinkDbType: string;
  open: boolean;
  onApply: (value: SyncForm) => void;
  onClose: () => void;
  onClosed: () => void;
  onDirtyChange: (dirty: boolean) => void;
}) {
  const [form, setForm] = useState<SyncForm>(() => structuredClone(value));

  const [mainTab, setMainTab] = useState<MainTab>("parameters");

  const [endpointTab, setEndpointTab] = useState<EndpointTab>("source");

  useEffect(() => {
    if (!open) {
      return;
    }

    setForm(structuredClone(value));
    setMainTab("parameters");
    setEndpointTab("source");
    onDirtyChange(false);
  }, [open]);

  useEffect(() => {
    if (!schemaEvolution && mainTab === "ddl") {
      setMainTab("parameters");
    }
  }, [schemaEvolution, mainTab]);

  const { query } = useConnectors();
  const defaults = query.data?.engineDefaults;
  if (!defaults) {
    if (open) return <div>暂时无法读取同步引擎配置，请检查服务版本和连接。</div>;
    return null;
  }

  const change = (mutate: (definition: SyncForm) => void) => {
    const next = structuredClone(form);

    mutate(next);

    setForm(next);

    onDirtyChange(JSON.stringify(next) !== JSON.stringify(value));
  };

  const setEndpointOption = (
    endpoint: Endpoint,
    key: string,
    optionValue: unknown,
    defaultValue: unknown,
  ) => {
    change((definition) => {
      const target = definition[endpoint].options;

      if (optionValue === defaultValue || optionValue === undefined || optionValue === null) {
        delete target[key];
        return;
      }

      if (
        typeof optionValue === "string" ||
        typeof optionValue === "number" ||
        typeof optionValue === "boolean"
      ) {
        target[key] = optionValue;
      }
    });
  };

  const resetEndpointOption = (endpoint: Endpoint, key: string) => {
    change((definition) => {
      delete definition[endpoint].options[key];
    });
  };

  const changeBehavior = (nextBehavior: DataSyncSchemaChangeBehavior) => {
    change((definition) => {
      definition.schema.behavior = nextBehavior;
    });
  };

  const changeEvent = (event: DataSyncSchemaChangeEvent, ignored: boolean) => {
    change((definition) => {
      const values = new Set(definition.schema.exclude ?? defaults.excludedEvents);

      if (ignored) {
        values.add(event);
      } else {
        values.delete(event);
      }

      definition.schema.exclude = SCHEMA_CHANGE_EVENTS.filter((item) => values.has(item));
    });
  };

  const behavior = form.schema.behavior ?? defaults.schemaBehavior;

  const excluded = form.schema.exclude ?? defaults.excludedEvents;

  return (
    <EditorDrawer
      title="高级配置"
      width={800}
      open={open}
      onClose={onClose}
      onClosed={onClosed}
      footer={
        <>
          <Button size="sm" variant="primary" onClick={() => onApply(structuredClone(form))}>
            确认
          </Button>

          <Button variant="secondary" size="sm" onClick={onClose}>
            取消
          </Button>
        </>
      }
    >
      <div className="pt-4">
        <Tabs value={mainTab} onValueChange={(next) => setMainTab(next as MainTab)}>
          <TabsList
            className="
              !h-[33px]
              !items-end
              !gap-0
              !border-b
              !border-[var(--yak-components-control-border)]
            "
          >
            <TabsTab value="parameters" className={MAIN_TAB_CLASS}>
              高级参数
            </TabsTab>

            {schemaEvolution ? (
              <TabsTab value="ddl" className={MAIN_TAB_CLASS}>
                DDL能力配置
              </TabsTab>
            ) : null}

            <TabsTab value="engine" className={MAIN_TAB_CLASS}>
              引擎参数配置
            </TabsTab>
          </TabsList>

          <TabsPanel value="parameters">
            <AdvancedParameters
              definition={form}
              sourceDbType={sourceDbType}
              sinkDbType={sinkDbType}
              endpointTab={endpointTab}
              onEndpointTabChange={setEndpointTab}
              onChange={setEndpointOption}
              onReset={resetEndpointOption}
            />
          </TabsPanel>

          {schemaEvolution ? (
            <TabsPanel value="ddl">
              <SchemaChangeConfig
                behavior={behavior}
                excluded={excluded}
                onBehaviorChange={changeBehavior}
                onEventChange={changeEvent}
              />
            </TabsPanel>
          ) : null}

          <TabsPanel value="engine">
            <EngineConfig defaults={defaults} definition={form} onChange={change} />
          </TabsPanel>
        </Tabs>
      </div>
    </EditorDrawer>
  );
}
