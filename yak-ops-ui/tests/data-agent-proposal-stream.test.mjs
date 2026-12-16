import assert from "node:assert/strict";
import { test } from "node:test";

import { parseAgentSseFrame } from "../apps/web/service/data-agent/stream.ts";

test("parses form proposal SSE events into a typed proposal payload", () => {
  const event = parseAgentSseFrame(`event: form_proposal
data: {"type":"form_proposal","proposal":{"proposalId":"prop_1","page":"data-sync.task.editor","formId":"data-sync-task-editor","mode":"update","version":1,"summary":"调整目标表","patch":[{"path":"/route/0/sink-table","value":"dwd.orders"}],"warnings":["请确认目标表存在"],"status":"pending","createdAt":"2026-12-16T00:00:00Z","expiresAt":"2026-12-16T00:30:00Z"}}

`);

  assert.equal(event?.type, "form_proposal");
  if (event?.type !== "form_proposal") return;
  assert.equal(event.proposal.proposalId, "prop_1");
  assert.equal(event.proposal.patch[0].path, "/route/0/sink-table");
  assert.equal(event.proposal.patch[0].value, "dwd.orders");
  assert.equal(event.proposal.status, "pending");
});

test("ignores malformed form proposal SSE events", () => {
  const event = parseAgentSseFrame(`event: form_proposal
data: {"type":"form_proposal","proposal":{"proposalId":"prop_1","page":"data-sync.task.editor","formId":"data-sync-task-editor","patch":"invalid"}}

`);
  assert.equal(event, null);
});
