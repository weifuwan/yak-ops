import assert from "node:assert/strict";
import test from "node:test";
import {
  apiTimeMillis,
  durationText,
  formatApiTime,
  setSessionTimeZone,
  toApiDateTime,
} from "../apps/web/utils/time.ts";

test("instance duration and display follow the API session, independently of browser TZ", (t) => {
  t.mock.method(Date, "now", () => Date.parse("2026-12-20T12:43:59Z"));
  for (const [zone, value] of [
    ["UTC", "2026-12-20 12:43:31"],
    ["Asia/Shanghai", "2026-12-20 20:43:31"],
    ["America/New_York", "2026-12-20 07:43:31"],
  ]) {
    setSessionTimeZone(zone);
    assert.equal(apiTimeMillis(0), 0);
    assert.equal(apiTimeMillis(new Date("2026-12-20T12:43:31Z")), apiTimeMillis(value));
    assert.equal(durationText(value, null, true), "28s");
    assert.equal(durationText(value, null, false), "-");
    assert.equal(durationText(null, null, true), "-");
    assert.equal(durationText(value, "2026-12-20T12:43:59Z", false), "28s");
    assert.equal(formatApiTime("2026-12-20T20:43:31+08:00"), value);
    assert.equal(formatApiTime(value, "Asia/Shanghai"), "2026-12-20 20:43:31");
    assert.equal(durationText("invalid", null, true), "-");
  }
});

test("wall times preserve seconds and use the correct calendar at DST changes", () => {
  setSessionTimeZone("America/New_York");
  assert.equal(durationText("2026-03-08 01:59:50", "2026-03-08 03:00:10", false), "20s");
  assert.equal(apiTimeMillis("2026-12-20T07:43:31"), Date.parse("2026-12-20T12:43:31Z"));
  assert.equal(toApiDateTime("2026-12-20T09:15"), "2026-12-20 09:15:00");
  assert.equal(toApiDateTime("2026-12-20T09:15:31"), "2026-12-20 09:15:31");
});
