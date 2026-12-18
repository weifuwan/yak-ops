import { useQuery } from "@tanstack/react-query";
import { useMemo } from "react";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";
import { getDataSyncCapabilities } from "@/service/data-sync";
import { connectorRegistry } from "@/service/data-sync/connectors/registry";

export function useConnectors() {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  const query = useQuery({
    queryKey: ["data-sync-capabilities", currentUser?.id, currentWorkspace?.id],
    queryFn: getDataSyncCapabilities,
    enabled: Boolean(currentUser?.id && currentWorkspace?.id),
  });
  const registry = useMemo(() => connectorRegistry(query.data), [query.data]);
  return { query, registry };
}
