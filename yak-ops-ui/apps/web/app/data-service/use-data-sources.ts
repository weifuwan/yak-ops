import { useQuery } from "@tanstack/react-query";
import { useMemo } from "react";

import { listDataSources } from "@/service/datasource";

export function useDataSources(scope: string) {
  const query = useQuery({
    queryKey: ["data-service", scope, "datasources"],
    queryFn: ({ signal }) => listDataSources({ pageNo: 1, pageSize: 200 }, signal),
    enabled: Boolean(scope),
    staleTime: 60_000,
  });
  const datasources = useMemo(
    () =>
      (query.data?.totalList ?? [])
        .map((item) => ({
          id: Number(item.id),
          name: item.name || `数据源 #${item.id}`,
          dbType: item.dbType,
        }))
        .filter((item) => Number.isSafeInteger(item.id) && item.id > 0),
    [query.data],
  );
  const names = useMemo(
    () => new Map(datasources.map((item) => [item.id, item.name])),
    [datasources],
  );
  return { datasources, names, query };
}
