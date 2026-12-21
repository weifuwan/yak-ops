import { fromDate, getLocalTimeZone, parseDateTime, toCalendarDateTime } from "@internationalized/date";

// DateJsonSerializer writes wall times in the authenticated request's zone.
let sessionZone = getLocalTimeZone();

export function setSessionTimeZone(zone?: string | null) {
  sessionZone = zone || getLocalTimeZone();
}

export function sessionTimeZone() {
  return sessionZone;
}

export function apiTimeMillis(value?: string | Date | number | null): number {
  if (value instanceof Date) return value.getTime();
  if (typeof value === "number") return value;
  if (!value) return NaN;
  const iso = value.replace(" ", "T");
  // CDC reports already carry a UTC designator or an explicit offset.
  if (/(?:Z|[+-]\d\d:\d\d)$/i.test(iso)) return Date.parse(iso);
  try {
    return parseDateTime(iso).toDate(sessionZone).getTime();
  } catch {
    return NaN;
  }
}

export function wallTime(date: Date, zone = sessionZone) {
  return toCalendarDateTime(fromDate(date, zone));
}

export function formatDateTime(date: Date, zone = sessionZone) {
  return wallTime(date, zone).toString().slice(0, 19).replace("T", " ");
}

export function formatApiTime(value?: string | null, zone = sessionZone): string {
  if (!value) return "—";
  const ms = apiTimeMillis(value);
  if (!Number.isFinite(ms)) return value;
  return formatDateTime(new Date(ms), zone);
}

export function durationText(
  start: string | null | undefined,
  end: string | null | undefined,
  active: boolean,
) {
  if (!start || (!end && !active)) return "-";
  let endMs = Date.now();
  if (end) endMs = apiTimeMillis(end);
  const elapsed = endMs - apiTimeMillis(start);
  if (!Number.isFinite(elapsed) || elapsed < 0) return "-";
  const seconds = Math.floor(elapsed / 1000);
  if (seconds < 60) return seconds + "s";
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return minutes + "m " + (seconds % 60) + "s";
  return Math.floor(minutes / 60) + "h " + (minutes % 60) + "m";
}

export function toApiDateTime(value: string) {
  const wall = value.replace("T", " ");
  if (wall.length === 16) return wall + ":00";
  return wall;
}
