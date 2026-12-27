import assert from "node:assert/strict";
import test from "node:test";

import {
  alertMetricLabel,
  alertThresholdText,
  authModeLabel,
  buildCodeSnippets,
  buildCurlCommand,
  buildExampleUrl,
  buildPostmanCollection,
  buildRuntimeUrl,
  callerTypeLabel,
  circuitStateLabel,
  extractNamedParameters,
  extractSelectFields,
  FILTER_FUNCTION_DETAILS,
  FILTER_FUNCTION_NAMES,
  filterEngineLabel,
  formatPercent,
  isDynamicSql,
  isValidIpOrCidr,
  formatRatioPercent,
  keyExpiryText,
  keyLastUsedText,
  maskPolicyLabel,
  maskTypeLabel,
  metricsScopeLabel,
  parameterLocationLabel,
  parameterOperatorLabel,
  parseFieldList,
  sampleParameterValue,
  validateFilterExpression,
  visibilityLabel,
  webhookStatusLabel,
} from "../apps/web/app/data-service/shared.ts";

test("parameter contract and alert labels stay user-facing", () => {
  assert.equal(parameterOperatorLabel("LIKE"), "LIKE 模糊匹配");
  assert.equal(parameterOperatorLabel("IN"), "IN 多值");
  assert.equal(parameterOperatorLabel(null), "= 等于");
  assert.equal(parameterLocationLabel("QUERY"), "Query 参数");
  assert.equal(parameterLocationLabel("BODY"), "Body 参数");
  assert.equal(alertMetricLabel("FAILURE_RATE"), "失败率");
  assert.equal(alertMetricLabel("SERVER_ERROR_RATE"), "服务端错误率（5xx）");
  assert.equal(alertMetricLabel("AVG_DURATION_MS"), "平均耗时");
  assert.equal(alertThresholdText("FAILURE_RATE", 20), "20%");
  assert.equal(alertThresholdText("SERVER_ERROR_RATE", 20), "20%");
  assert.equal(alertThresholdText("AVG_DURATION_MS", 500), "500 ms");
  assert.equal(webhookStatusLabel("SENT"), "已发送");
  assert.equal(visibilityLabel("PROJECT"), "项目可见");
  assert.equal(visibilityLabel("PRIVATE"), "仅负责人可见");
  assert.equal(filterEngineLabel("FUNCTION"), "内置函数");
  assert.equal(filterEngineLabel("SPEL"), "SpEL 表达式");
  assert.equal(filterEngineLabel(null), "内置函数");
  assert.equal(maskTypeLabel("PHONE"), "手机号");
  assert.equal(maskTypeLabel("CUSTOM"), "正则/自定义");
  assert.equal(maskTypeLabel(null), "-");
  assert.equal(maskPolicyLabel({ name: "手机号", maskType: "PHONE" }), "手机号");
  assert.equal(maskPolicyLabel({ name: "密码", maskType: "CUSTOM" }), "密码 · 正则/自定义");
  assert.deepEqual(parseFieldList(" id, name，id\ncode , "), ["id", "name", "code"]);
});

test("data service labels and metric formatters stay user-facing", () => {
  assert.equal(authModeLabel("NONE"), "无需鉴权");
  assert.equal(authModeLabel("API_KEY"), "API Key");
  assert.equal(authModeLabel("CUSTOM"), "CUSTOM");
  assert.equal(callerTypeLabel("PUBLIC"), "公网调用");
  assert.equal(callerTypeLabel("CONSOLE"), "控制台调试");
  assert.equal(callerTypeLabel("API_KEY"), "无效/未携带 Key");
  assert.equal(callerTypeLabel("API_KEY", "caller-a"), "caller-a");
  assert.equal(circuitStateLabel("CLOSED"), "正常");
  assert.equal(circuitStateLabel("OPEN"), "熔断中");
  assert.equal(
    metricsScopeLabel("CLUSTER_INVOCATION_LOCAL_RESILIENCE"),
    "集群调用统计（本机缓存/熔断）",
  );
  assert.equal(formatPercent(100), "100%");
  assert.equal(formatPercent(33.333), "33.3%");
  assert.equal(formatPercent(null), "0%");
  assert.equal(formatRatioPercent(0.256), "25.6%");
  assert.equal(keyExpiryText(null), "永不过期");
  assert.equal(keyLastUsedText(null), "从未使用");
  assert.equal(keyExpiryText("2026-12-25 10:00:00"), "2026-12-25 10:00:00");
});

test("runtime URL and cURL examples respect the configured public base", () => {
  const runtimePath = "/api/v1/data-service/runtime/order/query";
  assert.equal(
    buildRuntimeUrl(runtimePath, "https://api.example.com"),
    "https://api.example.com/yak-ops/api/v1/data-service/runtime/order/query",
  );
  assert.equal(
    buildRuntimeUrl(runtimePath, "https://api.example.com/yak-ops/"),
    "https://api.example.com/yak-ops/api/v1/data-service/runtime/order/query",
  );
  assert.equal(
    buildCurlCommand(
      "https://api.example.com/yak-ops/api/v1/data-service/runtime/order/query",
      ["id"],
      "API_KEY",
      true,
    ),
    "curl -X GET 'https://api.example.com/yak-ops/api/v1/data-service/runtime/order/query?id=<id>&pageNum=1&pageSize=20' \\\n" +
      "  -H 'X-API-Key: <YOUR_API_KEY>'",
  );
  assert.equal(
    buildCurlCommand("http://localhost:12345/yak-ops/api/v1/data-service/runtime/order/query"),
    "curl -X GET 'http://localhost:12345/yak-ops/api/v1/data-service/runtime/order/query'",
  );
});

test("dynamic SQL detection and foreach collection parameters", () => {
  const sql =
    "select id from orders where 1 = 1" +
    '<if test="name != null"> and name = :name</if>' +
    '<if test="ids != null"> and id in ' +
    '<foreach collection="ids" item="item" open="(" separator="," close=")">#{item}</foreach>' +
    "</if>";
  assert.equal(isDynamicSql(sql), true);
  assert.equal(isDynamicSql("select * from orders where id = :id"), false);
  assert.deepEqual(extractNamedParameters(sql), ["name", "ids"]);
});

test("filter expressions and IP rules validate before submission", () => {
  assert.equal(FILTER_FUNCTION_DETAILS.length, FILTER_FUNCTION_NAMES.length);
  assert.deepEqual(
    FILTER_FUNCTION_DETAILS.map((item) => item.name),
    FILTER_FUNCTION_NAMES,
  );
  assert.equal(validateFilterExpression("FUNCTION", "upper(name)"), undefined);
  assert.equal(validateFilterExpression("FUNCTION", "default(status, 'PAID')"), undefined);
  assert.match(validateFilterExpression("FUNCTION", "unknown(name)"), /不支持的函数/);
  assert.match(validateFilterExpression("FUNCTION", "upper(name"), /括号/);
  assert.match(validateFilterExpression("FUNCTION", "concat(name, 'x)"), /引号/);
  assert.equal(validateFilterExpression("SPEL", "status == 'paid' ? 'PAID' : status"), undefined);
  assert.match(validateFilterExpression("SPEL", "T(java.lang.Runtime)"), /类型引用/);
  assert.match(validateFilterExpression("SPEL", "new java.util.Date()"), /new 构造/);
  assert.match(validateFilterExpression("SPEL", "@bean.foo"), /Bean 引用/);
  assert.equal(isValidIpOrCidr("10.0.0.0/8"), true);
  assert.equal(isValidIpOrCidr("192.168.1.10"), true);
  assert.equal(isValidIpOrCidr("2001:db8::/32"), true);
  assert.equal(isValidIpOrCidr("not-an-ip"), false);
  assert.equal(isValidIpOrCidr("10.0.0.0/33"), false);
  assert.equal(isValidIpOrCidr("999.1.1.1"), false);
  assert.equal(isValidIpOrCidr("2001:db8:::1"), false);
});

test("select fields are inferred from SQL select list for wizard and filters", () => {
  assert.deepEqual(
    extractSelectFields(
      "select id, o.name as customer_name, sum(amount) total, `o`.`customer_id`, count(*) cnt " +
        "from orders o where id = :id",
    ),
    ["id", "customer_name", "total", "customer_id", "cnt"],
  );
  assert.deepEqual(extractSelectFields("select distinct id, name from orders"), ["id", "name"]);
  assert.deepEqual(extractSelectFields("select * from orders"), []);
  assert.deepEqual(extractSelectFields("select o.*, id from orders o"), ["id"]);
  assert.deepEqual(extractSelectFields("select id, (select max(x) from t2) as max_x from t1"), [
    "id",
    "max_x",
  ]);
});

test("named parameter extraction ignores literals, comments and casts", () => {
  const sql =
    "select id, ':ignored', \"also:ignored\" from orders " +
    "where tenant_id = :tenantId and amount >= :minAmount " +
    "and note <> 'it''s :ignored' and created_at > now()::timestamp " +
    "/* :ignored */ -- :ignored\n and tenant_id = :tenantId and status = :status";
  assert.deepEqual(extractNamedParameters(sql), ["tenantId", "minAmount", "status"]);
  assert.deepEqual(extractNamedParameters("select 1"), []);
});

test("documentation examples generate URL, code snippets and Postman collection", () => {
  const url = buildExampleUrl(
    "/api/v1/data-service/runtime/order/query",
    [
      { name: "id", type: "INTEGER" },
      { name: "status", example: "PAID" },
    ],
    "https://api.example.com",
  );
  assert.equal(
    url,
    "https://api.example.com/yak-ops/api/v1/data-service/runtime/order/query?id=1&status=PAID",
  );
  const snippets = buildCodeSnippets(url, "API_KEY");
  assert.match(snippets.curl, /X-API-Key/);
  assert.match(snippets.javascript, /fetch/);
  assert.match(snippets.python, /requests\.get/);
  const postman = buildPostmanCollection(
    "订单查询",
    null,
    url,
    [{ name: "id", type: "INTEGER" }],
    "API_KEY",
  );
  assert.equal(postman.info.name, "订单查询");
  assert.equal(postman.item[0].request.method, "GET");
  assert.equal(postman.item[0].request.header[0].key, "X-API-Key");
  assert.equal(sampleParameterValue("BOOLEAN"), "true");
});
