import { setSessionTimeZone } from "@/utils/time";
import { createContext, useEffect, useState, type ReactNode } from "react";

import { clearNativeDrafts } from "@/service/data-sync/native-draft";

import { getCurrentUser, type AuthUser } from "@/service/auth";

export interface AuthContextValue {
  currentUser?: AuthUser;
  loading: boolean;
  refreshCurrentUser: () => Promise<AuthUser>;
  clearCurrentUser: () => void;
}

export const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [currentUser, setCurrentUser] = useState<AuthUser>();
  const [loading, setLoading] = useState(true);

  const refreshCurrentUser = async () => {
    const user = await getCurrentUser();
    setSessionTimeZone(user.timeZone);
    setCurrentUser(user);
    return user;
  };

  const clearCurrentUser = () => {
    clearNativeDrafts();
    setSessionTimeZone();
    setCurrentUser(undefined);
  };

  useEffect(() => {
    let active = true;

    getCurrentUser({ skipErrorHandler: true })
      .then((user) => {
        if (!active) return;
        setSessionTimeZone(user.timeZone);
        setCurrentUser(user);
      })
      .catch(() => {
        if (active) setCurrentUser(undefined);
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, []);

  return (
    <AuthContext.Provider
      value={{
        currentUser,
        loading,
        refreshCurrentUser,
        clearCurrentUser,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}
