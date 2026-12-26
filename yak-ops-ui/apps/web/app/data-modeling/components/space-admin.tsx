import type { ReactNode } from "react";
import { useAuth } from "@/hooks/use-auth";
import { useWorkspace } from "@/hooks/use-workspace";

export function SpaceAdmin({ children }: { children: ReactNode }) {
  const { currentUser } = useAuth();
  const { currentWorkspace } = useWorkspace();
  if (!currentUser || !currentWorkspace) return null;
  return currentUser.userType === "ADMIN_USER" || currentWorkspace.ownerId === currentUser.id ? children : null;
}
