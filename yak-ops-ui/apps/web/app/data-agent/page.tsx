import { useCallback } from "react";
import { useLocation, useNavigate, useParams } from "react-router-dom";

import AppShell from "../layout/AppShell";
import type { AgentPageContext } from "@/service/data-agent";

import { DataAgentWelcome } from "./components/DataAgentWelcome";
import { DataAgentWorkspace } from "./components/DataAgentWorkspace";

const DATA_AGENT_PRODUCT_LABEL = "Data Agent";

type DataAgentLocationState = {
  initialPrompt?: string;
  pageContext?: AgentPageContext;
  returnTo?: string;
};

export function DataAgentPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { sessionId } = useParams<{ sessionId: string }>();
  const locationState = location.state as DataAgentLocationState | null;
  const initialPrompt = locationState?.initialPrompt ?? "";
  const pageContext = locationState?.pageContext;
  const returnTo = locationState?.returnTo;

  const handleSessionCreated = useCallback(
    (createdSessionId: string) => {
      navigate("/data-agent/sessions/" + encodeURIComponent(createdSessionId), {
        replace: true,
        state: pageContext ? { pageContext, returnTo } : undefined,
      });
    },
    [navigate, pageContext, returnTo],
  );

  const handleNewConversation = useCallback(() => {
    navigate("/data-agent/new");
  }, [navigate]);

  const handleSelectConversation = useCallback(
    (selectedSessionId: string) => {
      navigate("/data-agent/sessions/" + encodeURIComponent(selectedSessionId));
    },
    [navigate],
  );

  if (location.pathname === "/data-agent") {
    return (
      <DataAgentWelcome
        onEnter={(prompt = "") =>
          navigate("/data-agent/new", {
            state: { initialPrompt: prompt },
          })
        }
      />
    );
  }

  return (
    <AppShell
      productLabel={DATA_AGENT_PRODUCT_LABEL}
      productPath="/data-agent"
    >
      <DataAgentWorkspace
        sessionId={sessionId ?? null}
        initialPrompt={initialPrompt}
        pageContext={pageContext}
        returnTo={returnTo}
        enableInitialParticleTransition={!sessionId}
        onSessionCreated={handleSessionCreated}
        onNewConversation={handleNewConversation}
        onSelectConversation={handleSelectConversation}
      />
    </AppShell>
  );
}

export default DataAgentPage;
