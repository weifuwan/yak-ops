import { useQuery } from "@tanstack/react-query";
import { useEffect } from "react";
import { useSearchParams } from "react-router-dom";

import { listPublishedQualitySources } from "@/service/data-quality";
import { qualityKeys, useQualityScope } from "./query-keys";

export type QualityListPath = (
  area: "tables" | "monitors" | "executions",
  query?: string,
) => string;

export function usePublishedQualitySources() {
  const scope = useQualityScope();
  return useQuery({
    queryKey: [...qualityKeys.all(scope), "published-sources"],
    queryFn: ({ signal }) => listPublishedQualitySources(signal),
    enabled: Boolean(scope),
    staleTime: 0,
  });
}

export function useQualitySourceFilter() {
  const sources = usePublishedQualitySources();
  const [search, setSearch] = useSearchParams();
  const raw = search.get("datasourceId");
  const selected = sources.data?.find((item) => String(item.id) === raw);
  const invalid = raw !== null && sources.isSuccess && !sources.isFetching && !selected;

  useEffect(() => {
    if (!invalid) return;
    setSearch(
      (current) => {
        const next = new URLSearchParams(current);
        next.delete("datasourceId");
        next.delete("page");
        return next;
      },
      { replace: true },
    );
  }, [invalid, setSearch]);

  return {
    sources,
    datasourceId: selected?.id,
    ready: raw === null || !!selected,
  };
}
