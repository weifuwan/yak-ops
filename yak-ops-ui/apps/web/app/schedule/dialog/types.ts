export interface ScheduleDialogProps {
  workflowCode: number;
  workspaceId: string;
  published: boolean;
  editable: boolean;
  open: boolean;
  initialTab?: "config" | "history";
  onClose: () => void;
  onChanged: () => void;
  onViewInstance: (id: number) => void;
}
