import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuth } from "@/hooks/use-auth";
import { reviewApi, type Asset } from "@/service/data-modeling/review";

export function useModelAccess(projectCode: string) {
  const { currentUser } = useAuth();
  return useQuery({
    queryKey: ["modeling", "access", projectCode, currentUser?.id],
    queryFn: () => reviewApi.access(projectCode),
    enabled: Boolean(projectCode && currentUser?.id),
  });
}

export function useReview(asset: Asset) {
  const { currentUser } = useAuth();
  const client = useQueryClient();
  const access = useModelAccess(asset.projectCode);
  const prefix = ["modeling", "reviews", asset.projectCode, currentUser?.id];
  const query = useQuery({
    queryKey: [...prefix, asset.type, asset.id],
    queryFn: () => reviewApi.get(asset),
    enabled: Boolean(asset.projectCode && currentUser?.id && asset.id),
    refetchInterval: 30000,
  });
  const data = query.data;
  return {
    asset,
    data,
    prefix,
    failed: query.isError || access.isError,
    edit: asset.id ? Boolean(data?.edit && !query.isError) : Boolean(access.data?.write),
    admin: Boolean(access.data?.admin),
    pending: data?.state === "PENDING",
    refresh: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: prefix }),
        client.invalidateQueries({
          queryKey: ["modeling", "access", asset.projectCode, currentUser?.id],
        }),
      ]),
  };
}
export type ReviewContext = ReturnType<typeof useReview>;
