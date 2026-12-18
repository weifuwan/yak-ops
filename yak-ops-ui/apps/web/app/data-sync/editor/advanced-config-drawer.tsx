import {
  useEffect,
  useState,
  type ReactNode,
} from "react";
import {
  Button,
  Input,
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
  Tabs,
  TabsList,
  TabsPanel,
  TabsTab,
} from "@yak-ops/yak-ui";
import { CircleHelp } from "lucide-react";
import {
  SCHEMA_CHANGE_BEHAVIORS,
  SCHEMA_CHANGE_EVENTS,
  isOfflineSourceDefinition,
  type PipelineDefinition,
} from "@/service/data-sync/native-pipeline";
import type {
  DataSyncSchemaChangeBehavior,
  DataSyncSchemaChangeEvent,
} from "@/service/data-sync";
import { EditorDrawer } from "./layout/editor-drawer";
import { ConnectorParameterEditor } from "./connector-parameter-editor";

type MainTab = "parameters" | "ddl" | "engine";
type EndpointTab = "source" | "sink";
type Endpoint = "source" | "sink";

const BEHAVIOR_LABELS: Record<
  DataSyncSchemaChangeBehavior,
  string
> = {
  evolve: "严格同步",
  try_evolve: "尝试同步",
  lenient: "安全演进",
  ignore: "忽略变更",
  exception: "遇变更失败",
};

const EVENT_LABELS: Record<
  DataSyncSchemaChangeEvent,
  string
> = {
  "create.table": "新建表",
  "drop.table": "删除表",
  "add.column": "新增列",
  "drop.column": "删除列",
  "rename.column": "重命名列",
  "alter.column.type": "修改列类型",
  "truncate.table": "清空表",
  "alter.table.comment": "修改表注释",
};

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

function effectiveExcluded(
  definition: PipelineDefinition,
): DataSyncSchemaChangeEvent[] {
  const configured =
    definition.sink["exclude.schema.changes"];

  if (Array.isArray(configured)) {
    return configured;
  }

  return (
    definition.pipeline["schema.change.behavior"] ??
    "lenient"
  ) === "lenient"
    ? ["truncate.table", "drop.table"]
    : [];
}

export function AdvancedConfigDrawer({
  value,
  open,
  onApply,
  onClose,
  onClosed,
  onDirtyChange,
  sourceDbType,
  sinkDbType,
}: {
  value: PipelineDefinition;
  sourceDbType: string;
  sinkDbType: string;
  open: boolean;
  onApply: (value: PipelineDefinition) => void;
  onClose: () => void;
  onClosed: () => void;
  onDirtyChange: (dirty: boolean) => void;
}) {
  const [form, setForm] =
    useState<PipelineDefinition>(() =>
      structuredClone(value),
    );

  const [mainTab, setMainTab] =
    useState<MainTab>("parameters");

  const [endpointTab, setEndpointTab] =
    useState<EndpointTab>("source");

  useEffect(() => {
    if (!open) {
      return;
    }

    setForm(structuredClone(value));
    setMainTab("parameters");
    setEndpointTab("source");
    onDirtyChange(false);
  }, [open]);

  const offline = isOfflineSourceDefinition(form);

  useEffect(() => {
    if (offline && mainTab === "ddl") {
      setMainTab("parameters");
    }
  }, [offline, mainTab]);

  const change = (
    mutate: (
      definition: PipelineDefinition,
    ) => void,
  ) => {
    const next = structuredClone(form);

    mutate(next);

    setForm(next);

    onDirtyChange(
      JSON.stringify(next) !==
        JSON.stringify(value),
    );
  };

  const setEndpointOption = (
    endpoint: Endpoint,
    key: string,
    optionValue: unknown,
    defaultValue: unknown,
  ) => {
    change((definition) => {
      const target = definition[endpoint];

      if (optionValue === defaultValue || optionValue === undefined || optionValue === null) {
        delete target[key];
        return;
      }

      target[key] = optionValue;
    });
  };

  const resetEndpointOption = (
    endpoint: Endpoint,
    key: string,
  ) => {
    change((definition) => {
      delete definition[endpoint][key];
    });
  };

  const changeBehavior = (
    nextBehavior: DataSyncSchemaChangeBehavior,
  ) => {
    change((definition) => {
      definition.pipeline[
        "schema.change.behavior"
      ] = nextBehavior;
    });
  };

  const changeEvent = (
    event: DataSyncSchemaChangeEvent,
    ignored: boolean,
  ) => {
    change((definition) => {
      const values = new Set(
        effectiveExcluded(definition),
      );

      if (ignored) {
        values.add(event);
      } else {
        values.delete(event);
      }

      definition.sink[
        "exclude.schema.changes"
      ] = SCHEMA_CHANGE_EVENTS.filter(
        (item) => values.has(item),
      );
    });
  };

  const behavior =
    form.pipeline[
      "schema.change.behavior"
    ] ?? "lenient";

  const excluded = effectiveExcluded(form);

  return (
    <EditorDrawer
      title="高级配置"
      width={800}
      open={open}
      onClose={onClose}
      onClosed={onClosed}
      footer={
        <>
          <Button
            size="sm"
            variant="primary"
            onClick={() =>
              onApply(structuredClone(form))
            }
          >
            确认
          </Button>

          <Button variant="secondary"
            size="sm"
            onClick={onClose}
          >
            取消
          </Button>
        </>
      }
    >
      <div className="pt-4">
        <Tabs
          value={mainTab}
          onValueChange={(next) =>
            setMainTab(next as MainTab)
          }
        >
          <TabsList
            className="
              !h-[33px]
              !items-end
              !gap-0
              !border-b
              !border-[var(--yak-components-control-border)]
            "
          >
            <TabsTab
              value="parameters"
              className={MAIN_TAB_CLASS}
            >
              高级参数
            </TabsTab>

            {!offline ? (
              <TabsTab
                value="ddl"
                className={MAIN_TAB_CLASS}
              >
                DDL能力配置
              </TabsTab>
            ) : null}

            <TabsTab
              value="engine"
              className={MAIN_TAB_CLASS}
            >
              引擎参数配置
            </TabsTab>
          </TabsList>

          <TabsPanel value="parameters">
            <AdvancedParameters
              definition={form}
              sourceDbType={sourceDbType}
              sinkDbType={sinkDbType}
              endpointTab={endpointTab}
              onEndpointTabChange={
                setEndpointTab
              }
              onChange={
                setEndpointOption
              }
              onReset={
                resetEndpointOption
              }
            />
          </TabsPanel>

          {!offline ? (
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
            <EngineConfig
              definition={form}
              onChange={change}
            />
          </TabsPanel>
        </Tabs>
      </div>
    </EditorDrawer>
  );
}

function AdvancedParameters({
  definition,
  sourceDbType,
  sinkDbType,
  endpointTab,
  onEndpointTabChange,
  onChange,
  onReset,
}: {
  definition: PipelineDefinition;
  sourceDbType: string;
  sinkDbType: string;
  endpointTab: EndpointTab;
  onEndpointTabChange: (value: EndpointTab) => void;
  onChange: (
    endpoint: Endpoint,
    key: string,
    value: unknown,
    defaultValue: unknown,
  ) => void;
  onReset: (endpoint: Endpoint, key: string) => void;
}) {
  return (
    <div className="pt-4">
      <Tabs
        value={endpointTab}
        onValueChange={(next) => onEndpointTabChange(next as EndpointTab)}
      >
        <TabsList>
          <TabsTab value="source">来源参数</TabsTab>
          <TabsTab value="sink">目标参数</TabsTab>
        </TabsList>

        <TabsPanel value="source" className="pt-3">
          <ConnectorParameterEditor
            endpoint="source"
            direction="SOURCE"
            dbType={sourceDbType}
            connectorType={definition.source.type}
            values={definition.source}
            onChange={onChange}
            onReset={onReset}
          />
        </TabsPanel>

        <TabsPanel value="sink" className="pt-3">
          <ConnectorParameterEditor
            endpoint="sink"
            direction="SINK"
            dbType={sinkDbType}
            connectorType={definition.sink.type}
            values={definition.sink}
            onChange={onChange}
            onReset={onReset}
          />
        </TabsPanel>
      </Tabs>
    </div>
  );
}

function EngineConfig({
  definition,
  onChange,
}: {
  definition: PipelineDefinition;
  onChange: (
    mutate: (
      definition: PipelineDefinition,
    ) => void,
  ) => void;
}) {
  const streaming = definition.pipeline["execution.runtime-mode"] === "STREAMING";
  const parallelismValue =
    definition.pipeline.parallelism;

  const parallelism =
    typeof parallelismValue === "number"
      ? parallelismValue
      : Number(parallelismValue ?? 1);

  const timeZoneValue =
    definition.pipeline[
      "local-time-zone"
    ];

  const timeZone =
    typeof timeZoneValue === "string"
      ? timeZoneValue
      : "";

  const configuredFlinkConf = definition.pipeline["flink-conf"];
  const flinkConf =
    configuredFlinkConf &&
    typeof configuredFlinkConf === "object" &&
    !Array.isArray(configuredFlinkConf)
      ? configuredFlinkConf as Record<string, unknown>
      : {};
  const checkpointInterval =
    typeof flinkConf["execution.checkpointing.interval"] === "string"
      ? flinkConf["execution.checkpointing.interval"]
      : "30s";
  const retainedValue = Number(
    flinkConf["execution.checkpointing.num-retained"] ?? 3,
  );
  const retainedCheckpoints =
    Number.isInteger(retainedValue) && retainedValue >= 3
      ? retainedValue
      : 3;
  const checkpointDirectory =
    typeof flinkConf["execution.checkpointing.dir"] === "string"
      ? flinkConf["execution.checkpointing.dir"]
      : "";
  const restartAttemptsValue = Number(
    flinkConf["restart-strategy.fixed-delay.attempts"] ?? 3,
  );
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

  const updateFlinkConfig = (
    key: string,
    value: unknown,
  ) => {
    onChange((nextDefinition) => {
      const configured = nextDefinition.pipeline["flink-conf"];
      const nextFlinkConf =
        configured &&
        typeof configured === "object" &&
        !Array.isArray(configured)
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
    <div className="pt-4">
      <div className="overflow-hidden border border-[var(--yak-components-panel-border)]">
        <div className="grid grid-cols-[200px_220px_minmax(0,1fr)] bg-[var(--yak-color-hover)] text-xs font-medium text-[var(--yak-components-field-label)]">
          <div className="px-3 py-2">
            参数名称
          </div>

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
          defaultValue="1"
        >
          <Input
            type="number"
            size="small"
            variant="outlined"
            min={1}
            max={128}
            step={1}
            value={
              Number.isFinite(
                parallelism,
              )
                ? parallelism
                : 1
            }
            onChange={(event) => {
              const next = Number(
                event.target.value,
              );

              if (
                !Number.isInteger(
                  next,
                ) ||
                next < 1 ||
                next > 128
              ) {
                return;
              }

              onChange(
                (
                  nextDefinition,
                ) => {
                  if (next === 1) {
                    delete nextDefinition
                      .pipeline
                      .parallelism;
                  } else {
                    nextDefinition
                      .pipeline
                      .parallelism =
                      next;
                  }
                },
              );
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
              const next =
                event.target.value;

              onChange(
                (
                  nextDefinition,
                ) => {
                  if (next.trim()) {
                    nextDefinition
                      .pipeline[
                      "local-time-zone"
                    ] = next;
                  } else {
                    delete nextDefinition
                      .pipeline[
                      "local-time-zone"
                    ];
                  }
                },
              );
            }}
          />
        </EngineParameterRow>

        {streaming ? (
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
                          updateFlinkConfig(
                            "execution.checkpointing.interval",
                            event.target.value,
                          )
                        }
                      />
                    </EngineParameterRow>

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
                            updateFlinkConfig(
                              "restart-strategy.fixed-delay.attempts",
                              next,
                            );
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
                            updateFlinkConfig(
                              "execution.checkpointing.num-retained",
                              next,
                            );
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
                            event.target.value.trim()
                              ? event.target.value
                              : undefined,
                          )
                        }
                      />
                    </EngineParameterRow>
            
                    <EngineParameterRow
                      label="Checkpoint 存储"
                      description="为保证故障恢复能力，平台固定使用文件系统存储。"
                      defaultValue="filesystem"
                    >
                      <span className="text-[var(--yak-components-muted-text)]">
                        文件系统
                      </span>
                    </EngineParameterRow>
            
                    <EngineParameterRow
                      label="取消时保留"
                      description="停止任务后保留 Checkpoint，供后续恢复使用。"
                      defaultValue="RETAIN_ON_CANCELLATION"
                    >
                      <span className="text-[var(--yak-components-muted-text)]">
                        保留恢复点
                      </span>
                    </EngineParameterRow>
          </>
        ) : null}
      </div>
    </div>
  );
}

function EngineParameterRow({
  label,
  description,
  defaultValue,
  children,
}: {
  label: string;
  description: string;
  defaultValue: string;
  children: ReactNode;
}) {
  return (
    <div className="grid min-h-[48px] grid-cols-[200px_220px_minmax(0,1fr)] border-t border-[var(--yak-components-panel-border)] text-xs">
      <div className="flex items-center px-3">
        {label}
      </div>

      <div className="flex items-center border-l border-[var(--yak-components-panel-border)] px-3 py-2">
        {children}
      </div>

      <div className="border-l border-[var(--yak-components-panel-border)] px-3 py-2 leading-5 text-[var(--yak-components-muted-text)]">
        <div>
          {description}
        </div>

        <div>
          默认值：{defaultValue}
        </div>
      </div>
    </div>
  );
}

function SchemaChangeConfig({
  behavior,
  excluded,
  onBehaviorChange,
  onEventChange,
}: {
  behavior: DataSyncSchemaChangeBehavior;
  excluded: DataSyncSchemaChangeEvent[];
  onBehaviorChange: (
    behavior: DataSyncSchemaChangeBehavior,
  ) => void;
  onEventChange: (
    event: DataSyncSchemaChangeEvent,
    ignored: boolean,
  ) => void;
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
            <span>
              处理策略说明
            </span>

            <CircleHelp
              size={14}
              aria-hidden="true"
            />
          </PopoverTrigger>

          <PopoverContent
            side="bottom"
            align="end"
            className="w-[340px] max-w-[calc(100vw-2rem)] rounded-md p-4 text-xs leading-5"
          >
            <div className="space-y-1">
              <p>
                <strong>
                  严格同步：
                </strong>
                同步结构变更，失败时任务失败。
              </p>

              <p>
                <strong>
                  尝试同步：
                </strong>
                尝试将结构变更应用到目标端；若应用失败，任务继续运行。
              </p>

              <p>
                <strong>
                  安全演进：
                </strong>
                优先以安全方式处理结构变化。
              </p>

              <p>
                <strong>
                  忽略变更：
                </strong>
                不向目标端同步结构变更。
              </p>

              <p>
                <strong>
                  遇变更失败：
                </strong>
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
            SCHEMA_CHANGE_BEHAVIORS.map(
              (item) => [
                item,
                BEHAVIOR_LABELS[item],
              ],
            ),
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
            {SCHEMA_CHANGE_BEHAVIORS.map(
              (item) => (
                <SelectItem
                  key={item}
                  value={item}
                >
                  <SelectItemText>
                    {
                      BEHAVIOR_LABELS[
                        item
                      ]
                    }
                  </SelectItemText>

                  <SelectItemIndicator />
                </SelectItem>
              ),
            )}
          </SelectContent>
        </Select>
      </ConfigRow>

      <div className="h-px bg-[var(--yak-components-panel-border)]" />

      {SCHEMA_CHANGE_EVENTS.map(
        (event) => {
          const ignored =
            excluded.includes(event);

          return (
            <ConfigRow
              key={event}
              label={
                EVENT_LABELS[event]
              }
              required
            >
              <Select<
                "normal" | "ignore"
              >
                size="small"
                items={{
                  normal: "正常处理",
                  ignore: "忽略",
                }}
                value={
                  ignored
                    ? "ignore"
                    : "normal"
                }
                onValueChange={(
                  next,
                ) => {
                  if (next) {
                    onEventChange(
                      event,
                      next ===
                        "ignore",
                    );
                  }
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>

                <SelectContent>
                  <SelectItem value="normal">
                    <SelectItemText>
                      正常处理
                    </SelectItemText>

                    <SelectItemIndicator />
                  </SelectItem>

                  <SelectItem value="ignore">
                    <SelectItemText>
                      忽略
                    </SelectItemText>

                    <SelectItemIndicator />
                  </SelectItem>
                </SelectContent>
              </Select>
            </ConfigRow>
          );
        },
      )}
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
        {required ? (
          <span className="mr-1 text-[var(--yak-color-danger)]">
            *
          </span>
        ) : null}

        <span>
          {label}：
        </span>
      </div>

      <div className="min-w-0">
        {children}
      </div>
    </div>
  );
}
