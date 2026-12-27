import { PageHeader, Segmented } from "@yak-ops/yak-ui";
import { useLocation, useNavigate, useSearchParams } from "react-router-dom";

const views = [
  { value: "debug", label: "在线调试" },
  { value: "logs", label: "运行历史" },
] as const;

export function TestHeader() {
  const { pathname } = useLocation();
  const [search] = useSearchParams();
  const navigate = useNavigate();
  const apiId = search.get("apiId");
  return (
    <PageHeader
      title="API 测试"
      bordered
      className="shrink-0 items-center px-5 py-3"
      extra={
        <Segmented
          aria-label="API 测试视图"
          options={views}
          value={pathname.endsWith("/logs") ? "logs" : "debug"}
          onValueChange={(view) => {
            const params = new URLSearchParams();
            if (apiId) params.set("apiId", apiId);
            navigate({ pathname: "/data-service/" + view, search: params.toString() });
          }}
        />
      }
    />
  );
}
