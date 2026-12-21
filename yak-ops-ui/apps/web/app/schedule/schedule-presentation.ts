import { formatApiTime } from "@/utils/time";
export function formatScheduleTime(
  value?: string | null,
  timeZone?: string,
): string {
  return formatApiTime(value, timeZone);
}
