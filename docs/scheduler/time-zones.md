# Yak Ops 时间处理约定

## 与 DolphinScheduler 的关系

本次比对参考 [DolphinScheduler dev 的固定快照](https://github.com/apache/dolphinscheduler/tree/412cdbaae17aae8b2cbf5284adf7e6401df684c5)。仓库没有记录本次涉及的所有文件各自来自哪个版本，因此以下对比描述当前差异，不能用于推断迁移历史。

- 保留后端的 LoginHandlerInterceptor、ThreadLocalContext、DateUtils、DateJsonSerializer 和 Quartz。Spring 输出 Date 时使用请求时区。单看 Jackson 配置无法判断实际输出的时区。
- 上游前端登录后保存用户时区。Yak Ops 原本拿到了 timeZone，但计算运行时长时仍按浏览器本地时区解析。现在登录、刷新用户信息与退出都更新前端会话时区。
- 调度预览与 Quartz 对窗口的解释不同、补数未逐个保留调度时区、业务参数再次按系统时区计算，这些情况在对照快照中也存在。这里记录为 Yak Ops 的修正，后续合入上游变更时需复验。

## 各类时间的含义

| 场景 | 约定 |
| --- | --- |
| Web 请求 | 优先使用账号时区。账号留空时，浏览器通过 X-Yak-Time-Zone 提供时区，仅对本次会话请求生效。头缺失或不合法时回退 JVM 默认时区。可在账号菜单查看实际时区。 |
| 外部调用和 Agent | Token 请求忽略浏览器时区头。客户端以相同身份和请求头读取 /users/get-user-info 的 timeZone。Agent 时间工具返回 apiTimeZone 和 apiTime，平台显示时区由 YAK_OPS_PLATFORM_TIMEZONE 指定，默认 Asia/Shanghai。 |
| 实例与审计时间 | 无偏移日期时间按 API 会话时区解释。带 Z 或显式偏移的时间及 Unix 毫秒直接表示瞬间。时长按瞬间相减，缺开始时间或终态缺结束时间显示短横线。同步表格显示实例起止时间。 |
| 统计 | 数据集成按会话时区的自然日统计，使用当天零点至次日零点的左闭右开区间。运维最近 24 小时是滚动时长。 |
| 调度定义 | startTime 和 endTime 是 timezoneId 下的本地钟面时间。编辑时保留时分秒，沿用 ScheduleVO 和 Quartz 的存储约定。新建默认使用会话时区。预览和实际触发共用窗口转换。 |
| 补数和业务日期 | 新请求同时传递原有 backfillTimeList 和带时区的 zonedBackfillTimes。Master 按顺序消费，命令时区取自对应触发点。业务日期在命令时区按日历减一天。 |

## 发布与复验

1. 先升级 Master，再升级 API、Web 和 Agent。新 Master 可读旧补数请求。升级期间建议暂停提交跨时区补数。无需迁移表或改写历史时间，保留现有数据库、JVM 和 CDC 源端时区设置。
2. 使用未设置时区的账号和上海浏览器登录，检查账号菜单和 get-user-info 均显示 Asia/Shanghai。若开始时刻为 2026-12-20T12:43:31Z，界面应显示 20:43:31。到 12:43:59Z 时耗时应为 28s。账号明确设置 UTC 后，显示 12:43:31，耗时仍为 28s。
3. 用不同于调度时区的账号打开已有调度，核对起止时间、预览和保存后重新打开的值。复验跨自然日统计与串行补数。
4. 旧接口的无偏移时间在夏令时回拨的重复小时内无法唯一确定瞬间。需要精确区分时应使用带偏移的时间或时间戳。历史数据若已写错时刻，需另行核对原始记录。
