import { useEffect, useMemo, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Plus, Trash2 } from "lucide-react";
import {
  Button,
  Input,
  Modal,
  Select,
  SelectContent,
  SelectItem,
  SelectItemIndicator,
  SelectItemText,
  SelectTrigger,
  SelectValue,
} from "@yak-ops/yak-ui";

import { useAuth } from "@/hooks/use-auth";
import { listAlertGroups } from "@/service/alert";
import { listEnvironments } from "@/service/environment";
import type { WorkflowDefinitionRecord } from "@/service/workflow/definition";
import {
  startWorkflowInstance,
  type WorkflowFailureStrategy,
  type WorkflowPriority,
  type WorkflowWarningType,
} from "@/service/workflow/execution";
import { listTenants } from "@/service/user";
import { listWorkerGroupNames } from "@/service/worker-group";
import {
  parseGlobalParameters,
} from "../workflow-editor/panels/workflow-side-panel/shared/utils";
import type {
  GlobalParameter,
} from "../workflow-editor/panels/workflow-side-panel/shared/types";
import { useDataDevelopmentWorkbench } from "../workbench-context";

type Props = {
  workflow: WorkflowDefinitionRecord | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
};

type RunParameter = GlobalParameter & {
  id: string;
  isGlobal: boolean;
};

const FAILURE_STRATEGIES: Record<WorkflowFailureStrategy, string> = {
  END: "失败即结束",
  CONTINUE: "失败后继续",
};

const PRIORITIES: Record<WorkflowPriority, string> = {
  HIGHEST: "最高",
  HIGH: "高",
  MEDIUM: "中",
  LOW: "低",
  LOWEST: "最低",
};

const WARNING_TYPES: Record<WorkflowWarningType, string> = {
  NONE: "不通知",
  FAILURE: "仅失败时通知",
  SUCCESS: "仅成功时通知",
  ALL: "成功或失败都通知",
};

function createGlobalRunParameters(value?: string | null): RunParameter[] {
  return parseGlobalParameters(value)
    .filter((parameter) => parameter.direct === "IN")
    .map((parameter, index) => ({
      ...parameter,
      id: "global-" + index + "-" + parameter.prop,
      isGlobal: true,
    }));
}

export function WorkflowRunDialog({ workflow, open, onOpenChange }: Props) {
  const { currentUser } = useAuth();
  const { openWorkflowInstance } = useDataDevelopmentWorkbench();
  const [workerGroup, setWorkerGroup] = useState("default");
  const [tenantCode, setTenantCode] = useState("default");
  const [environmentCode, setEnvironmentCode] = useState("-1");
  const [failureStrategy, setFailureStrategy] =
    useState<WorkflowFailureStrategy>("END");
  const [priority, setPriority] = useState<WorkflowPriority>("MEDIUM");
  const [warningType, setWarningType] = useState<WorkflowWarningType>("NONE");
  const [warningGroupId, setWarningGroupId] = useState<number | undefined>();
  const [parameters, setParameters] = useState<RunParameter[]>([]);
  const [running, setRunning] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const nextParameterId = useRef(0);
  const tenantInitialized = useRef(false);

  const initialParameters = useMemo(
    () => createGlobalRunParameters(workflow?.globalParams),
    [workflow?.code, workflow?.globalParams],
  );

  const groupsQuery = useQuery({
    queryKey: ["data-development", "manual-run", "worker-groups"],
    queryFn: ({ signal }) => listWorkerGroupNames(signal),
    enabled: open,
  });

  const environmentsQuery = useQuery({
    queryKey: ["data-development", "manual-run", "environments"],
    queryFn: ({ signal }) =>
      listEnvironments({ pageNo: 1, pageSize: 100 }, signal),
    enabled: open,
  });

  const tenantsQuery = useQuery({
    queryKey: ["data-development", "manual-run", "tenants"],
    queryFn: () => listTenants(),
    enabled: open,
  });

  const alertGroupsQuery = useQuery({
    queryKey: ["data-development", "manual-run", "alert-groups"],
    queryFn: () => listAlertGroups(),
    enabled: open && warningType !== "NONE",
  });

  const groups = useMemo(() => {
    const values = groupsQuery.data ?? [];
    return values.includes("default") ? values : ["default", ...values];
  }, [groupsQuery.data]);

  const environments = environmentsQuery.data?.totalList ?? [];
  const availableEnvironments = useMemo(
    () =>
      environments.filter(
        (environment) =>
          !environment.workerGroups?.length ||
          environment.workerGroups.includes(workerGroup),
      ),
    [environments, workerGroup],
  );

  const tenants = tenantsQuery.data ?? [];
  const tenantOptions = useMemo(() => {
    const options = tenants.map((tenant) => ({
      value: tenant.tenantCode,
      label: tenant.tenantCode,
    }));
    if (!options.some((option) => option.value === "default")) {
      options.unshift({ value: "default", label: "default" });
    }
    return options;
  }, [tenants]);

  const alertGroups = alertGroupsQuery.data ?? [];
  const isOnline = workflow?.releaseState?.toUpperCase() === "ONLINE";
  const notificationPending =
    warningType !== "NONE" &&
    (alertGroupsQuery.isPending || alertGroupsQuery.isFetching);
  const notificationInvalid =
    warningType !== "NONE" &&
    (alertGroupsQuery.isError ||
      alertGroups.length === 0 ||
      !warningGroupId ||
      !alertGroups.some((group) => group.id === warningGroupId));

  useEffect(() => {
    if (!open) {
      tenantInitialized.current = false;
      return;
    }
    tenantInitialized.current = false;
    nextParameterId.current = 0;
    setWorkerGroup("default");
    setTenantCode("default");
    setEnvironmentCode("-1");
    setFailureStrategy("END");
    setPriority("MEDIUM");
    setWarningType("NONE");
    setWarningGroupId(undefined);
    setParameters(initialParameters);
    setError(null);
  }, [open, workflow?.code, workflow?.globalParams, initialParameters]);

  useEffect(() => {
    if (!open || !tenantsQuery.isSuccess || tenantInitialized.current) return;
    const preferred =
      tenants.find((tenant) => tenant.id === currentUser?.tenantId) ??
      tenants.find((tenant) => tenant.tenantCode === "default") ??
      tenants[0];
    setTenantCode(preferred?.tenantCode ?? "default");
    tenantInitialized.current = true;
  }, [open, tenantsQuery.isSuccess, tenants, currentUser?.tenantId]);

  useEffect(() => {
    if (
      warningType === "NONE" ||
      alertGroups.length === 0 ||
      alertGroups.some((group) => group.id === warningGroupId)
    ) {
      return;
    }
    setWarningGroupId(alertGroups[0].id);
  }, [alertGroups, warningGroupId, warningType]);

  useEffect(() => {
    if (
      environmentCode !== "-1" &&
      !availableEnvironments.some(
        (environment) => String(environment.code) === environmentCode,
      )
    ) {
      setEnvironmentCode("-1");
    }
  }, [availableEnvironments, environmentCode]);

  const updateParameter = (id: string, patch: Partial<RunParameter>) => {
    setParameters((current) =>
      current.map((parameter) =>
        parameter.id === id ? { ...parameter, ...patch } : parameter,
      ),
    );
    setError(null);
  };

  const addParameter = () => {
    nextParameterId.current += 1;
    setParameters((current) => [
      ...current,
      {
        id: "custom-" + nextParameterId.current,
        prop: "",
        direct: "IN",
        type: "VARCHAR",
        value: "",
        sensitive: false,
        isGlobal: false,
      },
    ]);
  };

  const removeParameter = (id: string) => {
    setParameters((current) =>
      current.filter((parameter) => parameter.id !== id),
    );
  };

  const run = async () => {
    if (!workflow || !isOnline || running) return;

    const startParams: Record<string, string> = {};
    for (const parameter of parameters) {
      const key = parameter.prop.trim();
      if (!key) {
        setError("参数名不能为空");
        return;
      }
      if (Object.prototype.hasOwnProperty.call(startParams, key)) {
        setError("参数名不能重复：" + key);
        return;
      }
      startParams[key] = parameter.value ?? "";
    }

    if (warningType !== "NONE" && notificationInvalid) {
      setError(
        alertGroupsQuery.isError
          ? "通知组加载失败"
          : alertGroups.length === 0
            ? "暂无可用通知组"
            : "请选择通知组",
      );
      return;
    }

    setRunning(true);
    setError(null);
    try {
      const result = await startWorkflowInstance(String(workflow.code), {
        workerGroup,
        tenantCode,
        environmentCode: Number(environmentCode),
        failureStrategy,
        workflowInstancePriority: priority,
        warningType,
        warningGroupId: warningType === "NONE" ? undefined : warningGroupId,
        startParams,
      });
      onOpenChange(false);
      openWorkflowInstance(
        result.workflowInstanceId,
        workflow.name + " · 运行 #" + result.workflowInstanceId,
      );
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "工作流启动失败");
    } finally {
      setRunning(false);
    }
  };

  return (
    <Modal
      open={open && Boolean(workflow)}
      centered
      width={560}
      title={
        <div className="flex min-w-0 flex-col gap-0.5">
          {workflow ? (
            <span className="truncate text-xs font-normal leading-4 text-[var(--yak-components-field-description)]">
              {workflow.name}
            </span>
          ) : null}
          <span>运行工作流</span>
        </div>
      }
      onClose={() => {
        if (!running) onOpenChange(false);
      }}
      bodyClassName="space-y-4"
      footer={
        <>
          <Button
            size="sm"
            variant="secondary"
            onClick={() => onOpenChange(false)}
            isDisabled={running}
          >
            取消
          </Button>
          <Button
            size="sm"
            variant="primary"
            onClick={() => void run()}
            isPending={running}
            isDisabled={
              running ||
              !isOnline ||
              notificationPending ||
              notificationInvalid
            }
          >
            {running ? "启动中..." : "开始运行"}
          </Button>
        </>
      }
    >
      {workflow ? (
        <div className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <div className="grid min-w-0 gap-1.5">
              <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">Worker Group</div>
              <Select<string>
                size="small"
                items={Object.fromEntries(groups.map((group) => [group, group]))}
                value={workerGroup}
                disabled={groupsQuery.isPending || groupsQuery.isFetching}
                onValueChange={(next) => {
                  if (next) setWorkerGroup(next);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {groups.map((group) => (
                    <SelectItem key={group} value={group}>
                      <SelectItemText>{group}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="grid min-w-0 gap-1.5">
              <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">租户</div>
              <Select<string>
                size="small"
                items={Object.fromEntries(
                  tenantOptions.map((tenant) => [tenant.value, tenant.label]),
                )}
                value={tenantCode}
                disabled={tenantsQuery.isPending || tenantsQuery.isFetching}
                onValueChange={(next) => {
                  if (next) setTenantCode(next);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {tenantOptions.map((tenant) => (
                    <SelectItem key={tenant.value} value={tenant.value}>
                      <SelectItemText>{tenant.label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="grid min-w-0 gap-1.5">
              <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">执行环境</div>
              <Select<string>
                size="small"
                items={Object.fromEntries([
                  ["-1", "不使用环境"],
                  ...availableEnvironments.map((environment) => [
                    String(environment.code),
                    environment.name,
                  ]),
                ])}
                value={environmentCode}
                disabled={
                  environmentsQuery.isPending || environmentsQuery.isFetching
                }
                onValueChange={(next) => {
                  if (next) setEnvironmentCode(next);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="-1">
                    <SelectItemText>不使用环境</SelectItemText>
                    <SelectItemIndicator />
                  </SelectItem>
                  {availableEnvironments.map((environment) => (
                    <SelectItem
                      key={String(environment.code)}
                      value={String(environment.code)}
                    >
                      <SelectItemText>{environment.name}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="grid min-w-0 gap-1.5">
              <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">失败策略</div>
              <Select<WorkflowFailureStrategy>
                size="small"
                items={FAILURE_STRATEGIES}
                value={failureStrategy}
                onValueChange={(next) => {
                  if (next) setFailureStrategy(next);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {Object.entries(FAILURE_STRATEGIES).map(([value, label]) => (
                    <SelectItem
                      key={value}
                      value={value as WorkflowFailureStrategy}
                    >
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="grid min-w-0 gap-1.5">
              <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">实例优先级</div>
              <Select<WorkflowPriority>
                size="small"
                items={PRIORITIES}
                value={priority}
                onValueChange={(next) => {
                  if (next) setPriority(next);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {Object.entries(PRIORITIES).map(([value, label]) => (
                    <SelectItem key={value} value={value as WorkflowPriority}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="grid min-w-0 gap-1.5">
              <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">通知策略</div>
              <Select<WorkflowWarningType>
                size="small"
                items={WARNING_TYPES}
                value={warningType}
                onValueChange={(next) => {
                  if (!next) return;
                  setWarningType(next);
                  if (next === "NONE") setWarningGroupId(undefined);
                }}
              >
                <SelectTrigger variant="outlined">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {Object.entries(WARNING_TYPES).map(([value, label]) => (
                    <SelectItem key={value} value={value as WorkflowWarningType}>
                      <SelectItemText>{label}</SelectItemText>
                      <SelectItemIndicator />
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            {warningType !== "NONE" ? (
              <div className="grid min-w-0 gap-1.5">
                <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">通知组</div>
                <Select<string>
                  size="small"
                  items={Object.fromEntries(
                    alertGroups.map((group) => [
                      String(group.id),
                      group.groupName,
                    ]),
                  )}
                  value={warningGroupId ? String(warningGroupId) : null}
                  disabled={
                    alertGroupsQuery.isPending ||
                    alertGroupsQuery.isFetching ||
                    alertGroups.length === 0
                  }
                  onValueChange={(next) => {
                    if (next) setWarningGroupId(Number(next));
                  }}
                >
                  <SelectTrigger variant="outlined">
                    <SelectValue placeholder="请选择通知组" />
                  </SelectTrigger>
                  <SelectContent>
                    {alertGroups.map((group) => (
                      <SelectItem key={group.id} value={String(group.id)}>
                        <SelectItemText>{group.groupName}</SelectItemText>
                        <SelectItemIndicator />
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
            ) : null}
          </div>

          {warningType !== "NONE" && alertGroupsQuery.isError ? (
            <div className="flex items-center gap-2 text-xs text-[var(--yak-components-danger-text)]">
              通知组加载失败
              <Button
                size="sm"
                variant="ghost"
                onClick={() => void alertGroupsQuery.refetch()}
              >
                重试
              </Button>
            </div>
          ) : null}
          {warningType !== "NONE" &&
          alertGroupsQuery.isSuccess &&
          alertGroups.length === 0 ? (
            <div className="text-xs text-[var(--yak-components-danger-text)]">
              暂无可用通知组
            </div>
          ) : null}

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <div className="w-fit text-[13px] font-medium leading-5 text-[var(--yak-components-field-label)]">运行参数</div>
              <Button
                size="sm"
                variant="ghost"
                onClick={addParameter}
                isDisabled={running}
              >
                <Plus size={13} />
                添加参数
              </Button>
            </div>

            {parameters.length === 0 ? (
              <div className="py-3 text-center text-xs text-[#98a2b3]">
                暂无输入参数
              </div>
            ) : (
              <div className="space-y-2">
                {parameters.map((parameter) => (
                  <div
                    key={parameter.id}
                    className="grid grid-cols-[minmax(0,0.9fr)_minmax(0,1.1fr)_28px] items-center gap-2"
                  >
                    <div className="min-w-0">
                      {parameter.isGlobal ? (
                        <div className="flex h-8 items-center truncate rounded-md border border-[#e5e7eb] bg-[#f8f9fb] px-2 text-xs text-[#344054]">
                          {parameter.prop}
                        </div>
                      ) : (
                        <Input
                          size="small"
                          variant="outlined"
                          value={parameter.prop}
                          placeholder="参数名"
                          disabled={running}
                          onChange={(event) =>
                            updateParameter(parameter.id, {
                              prop: event.target.value,
                            })
                          }
                        />
                      )}
                      <div className="mt-1 text-[10px] leading-4 text-[#98a2b3]">
                        {parameter.type}
                        {parameter.sensitive ? " · 敏感" : ""}
                      </div>
                    </div>

                    <Input
                      size="small"
                      variant="outlined"
                      type={parameter.sensitive ? "password" : "text"}
                      value={parameter.value}
                      placeholder="参数值"
                      disabled={running}
                      onFocus={(event) => {
                        if (parameter.sensitive) event.currentTarget.select();
                      }}
                      onChange={(event) =>
                        updateParameter(parameter.id, {
                          value: event.target.value,
                        })
                      }
                    />

                    {parameter.isGlobal ? (
                      <span />
                    ) : (
                      <Button
                        size="sm"
                        variant="ghost"
                        className="!px-1"
                        title="删除参数"
                        aria-label="删除参数"
                        isDisabled={running}
                        onClick={() => removeParameter(parameter.id)}
                      >
                        <Trash2 size={14} />
                      </Button>
                    )}
                  </div>
                ))}
              </div>
            )}
          </div>

          {!isOnline ? (
            <div className="text-xs text-[var(--yak-components-danger-text)]">
              请先发布工作流
            </div>
          ) : null}
          {error ? (
            <div
              role="alert"
              className="rounded-[4px] bg-[#fff2f0] px-3 py-2 text-[12px] leading-5 text-[#d4380d]"
            >
              {error}
            </div>
          ) : null}
        </div>
      ) : null}
    </Modal>
  );
}
