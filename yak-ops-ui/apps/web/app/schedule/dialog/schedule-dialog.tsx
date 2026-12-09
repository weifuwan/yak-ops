import { useState } from "react";
import {
  Alert,
  Button,
  Modal,
  Spinner,
  Tabs,
  TabsList,
  TabsPanel,
  TabsTab,
} from "@yak-ops/yak-ui";
import { ScheduleForm } from "../form/schedule-form";
import { ScheduleFireHistory } from "../history/fire-history";
import { useScheduleSession } from "./use-schedule-session";
import type { ScheduleDialogProps } from "./types";

export function ScheduleDialog(props: ScheduleDialogProps) {
  return props.open ? (
    <ScheduleDialogSession
      key={`${props.workspaceId}/${props.workflowCode}/${props.initialTab ?? "config"}`}
      {...props}
    />
  ) : null;
}

function ScheduleDialogSession({
  workflowCode,
  workspaceId,
  published,
  editable,
  onClose,
  onChanged,
  onViewInstance,
  initialTab,
}: ScheduleDialogProps) {
  const [pendingInstanceId, setPendingInstanceId] = useState<number>();
  const session = useScheduleSession({
    workflowCode,
    workspaceId,
    published,
    onClose,
    onChanged,
    initialTab,
  });
  const {
    tab,
    setTab,
    query,
    schedule,
    scheduleOnline,
    form,
    setForm,
    dirty,
    pending,
    previewing,
    previewTimes,
    alertValid,
    setAlertValid,
    confirmation,
    setConfirmation,
    preview,
    save,
    toggle,
    remove,
    refresh,
    close,
  } = session;

  return (
    <>
      <Modal
        open
        onClose={close}
        title="离线同步调度"
        width={720}
        footer={
          tab === "config" ? (
            <>
              <div className="mr-auto">
                {schedule && editable ? (
                  <Button
                    size="sm"
                    variant="danger"
                    isDisabled={pending || scheduleOnline}
                    onClick={() => setConfirmation("delete")}
                  >
                    删除调度
                  </Button>
                ) : null}
              </div>
              <Button size="sm" variant="secondary" isDisabled={pending || previewing} onClick={close}>
                关闭
              </Button>
              <Button
                size="sm"
                variant="primary"
                isPending={pending}
                isDisabled={
                  !editable ||
                  query.isPending ||
                  query.isError ||
                  scheduleOnline ||
                  (!schedule && !published) ||
                  !dirty ||
                  !alertValid ||
                  !form.crontab.trim()
                }
                onClick={() => void save()}
              >
                保存配置
              </Button>
            </>
          ) : (
            <Button size="sm" variant="secondary" onClick={close}>
              关闭
            </Button>
          )
        }
      >
        <Tabs value={tab} onValueChange={(value) => setTab(value as "config" | "history")}>
          <TabsList>
            <TabsTab value="config">配置</TabsTab>
            <TabsTab value="history">执行记录</TabsTab>
          </TabsList>

          <TabsPanel value="config" className="space-y-4 pt-4">
            {query.isPending ? (
              <div className="flex justify-center py-8">
                <Spinner label="加载调度配置" />
              </div>
            ) : query.isError ? (
              <Alert>
                <div className="flex items-center justify-between gap-3">
                  <span>调度配置加载失败，请重新加载。</span>
                  <Button size="sm" variant="secondary" onClick={() => void refresh()}>
                    重新加载
                  </Button>
                </div>
              </Alert>
            ) : (
              <>
                <div className="flex flex-wrap items-center justify-between gap-3 rounded-md bg-[#f7f8fa] px-3 py-2.5">
                  <div className="flex min-w-0 items-center gap-2 text-xs">
                    <span
                      className={[
                        "size-2 shrink-0 rounded-full",
                        scheduleOnline ? "bg-[#26a24a]" : "bg-[#aab1bc]",
                      ].join(" ")}
                    />
                    <span className="font-medium text-[#344054]">
                      {schedule ? (scheduleOnline ? "调度已启用" : "调度已停用") : "尚未配置调度"}
                    </span>
                    {schedule?.updateTime ? (
                      <span className="text-[#98a2b3]">更新于 {new Date(schedule.updateTime).toLocaleString("zh-CN", { hour12: false })}</span>
                    ) : null}
                  </div>
                  {schedule ? (
                    <Button
                      size="sm"
                      variant={scheduleOnline ? "danger" : "secondary"}
                      isPending={pending}
                      isDisabled={!editable || pending || dirty || (!scheduleOnline && !published)}
                      onClick={() => void toggle()}
                    >
                      {scheduleOnline ? "下线调度" : "启用调度"}
                    </Button>
                  ) : null}
                </div>

                {!schedule && !published ? (
                  <Alert>请先发布离线同步任务，再创建调度。</Alert>
                ) : null}
                {schedule && !published && !scheduleOnline ? (
                  <Alert>任务当前未发布，调度保持停用状态；重新发布后可手动启用。</Alert>
                ) : null}
                <ScheduleForm
                  value={form}
                  onChange={setForm}
                  disabled={!editable || pending || scheduleOnline}
                  previewing={previewing}
                  previewTimes={previewTimes}
                  onPreview={() => void preview()}
                  onAlertValidChange={setAlertValid}
                />
                {!alertValid ? (
                  <div className="text-xs text-[var(--yak-components-danger-text)]">
                    通知策略尚未通过校验，请展开高级配置检查通知组。
                  </div>
                ) : null}
                {scheduleOnline ? (
                  <div className="text-xs text-[#98a2b3]">
                    请先下线调度，再修改配置。
                  </div>
                ) : null}
                <div className="text-xs text-[#98a2b3]">
                  保存配置不会自动启用调度；已上线任务需要手动启用。
                </div>
              </>
            )}
          </TabsPanel>

          <TabsPanel value="history" className="pt-4">
            {tab === "history" ? (
              <ScheduleFireHistory
                workflowCode={workflowCode}
                workspaceId={workspaceId}
                timeZone={schedule?.timezoneId || form.timezoneId}
                onViewInstance={(id) => {
                  if (dirty) {
                    setPendingInstanceId(id);
                    setConfirmation("discard");
                    return;
                  }
                  onClose();
                  onViewInstance(id);
                }}
              />
            ) : null}
          </TabsPanel>
        </Tabs>
      </Modal>

      <Modal
        open={Boolean(confirmation)}
        title={confirmation === "delete" ? "删除调度" : "放弃修改"}
        onClose={() => setConfirmation(undefined)}
        width={420}
        footer={
          <>
            <Button
              size="sm"
              variant="secondary"
              onClick={() => {
                setConfirmation(undefined);
                setPendingInstanceId(undefined);
              }}
            >
              取消
            </Button>
            <Button
              size="sm"
              variant="danger"
              onClick={() => {
                if (confirmation === "delete") {
                  void remove();
                } else {
                  const instanceId = pendingInstanceId;
                  setConfirmation(undefined);
                  setPendingInstanceId(undefined);
                  onClose();
                  if (instanceId !== undefined) onViewInstance(instanceId);
                }
              }}
            >
              确认
            </Button>
          </>
        }
      >
        <p className="text-sm text-[#475467]">
          {confirmation === "delete"
            ? "删除后不再按计划触发，已经创建的工作流实例不受影响。"
            : "未保存的调度修改将被丢弃。"}
        </p>
      </Modal>
    </>
  );
}
