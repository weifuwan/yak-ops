"""Host-side clock tool: the authoritative current time for the model."""

from __future__ import annotations

import json
from datetime import UTC, datetime
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from agentscope.tool import FunctionTool

from yak_agent.config import PLATFORM_TIMEZONE
from yak_agent.yak_client import YakAuth

_WEEKDAYS = ("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
_API_TIME_FORMAT = "%Y-%m-%d %H:%M:%S"


def build_time_tools(auth: YakAuth | None = None) -> list[FunctionTool]:
    def get_current_time() -> str:
        """获取当前时间和时区。涉及今天、昨天、最近 N 小时或任务耗时，先调用本工具。
        iso 是平台时间，utc 是 UTC 时间，epochMillis 是 Unix 毫秒。
        无偏移的实例时间按 apiTimeZone 解释并与 apiTime 比较。若为空，先确认接口时区。
        """
        platform = datetime.now(ZoneInfo(PLATFORM_TIMEZONE))
        utc = platform.astimezone(UTC)
        api_zone = auth.api_time_zone if auth else None
        api_time = None
        if api_zone:
            try:
                api_time = platform.astimezone(ZoneInfo(api_zone)).strftime(_API_TIME_FORMAT)
            except (ValueError, ZoneInfoNotFoundError):
                api_zone = None
        return json.dumps(
            {
                "timezone": PLATFORM_TIMEZONE,
                "iso": platform.isoformat(timespec="seconds"),
                "utc": utc.isoformat(timespec="seconds").replace("+00:00", "Z"),
                "apiUtcTime": utc.strftime(_API_TIME_FORMAT),
                "apiTimeZone": api_zone,
                "apiTime": api_time,
                "date": platform.strftime("%Y-%m-%d"),
                "time": platform.strftime("%H:%M:%S"),
                "weekday": _WEEKDAYS[platform.weekday()],
                "epochMillis": int(platform.timestamp() * 1000),
            },
            ensure_ascii=False,
        )

    return [FunctionTool(get_current_time, is_read_only=True, is_concurrency_safe=True)]
