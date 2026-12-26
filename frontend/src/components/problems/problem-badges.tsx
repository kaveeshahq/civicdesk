"use client";

import { Lightbulb } from "lucide-react";

import { StatusBadge } from "@/components/status-badge";
import type { ProblemAction, ProblemStatus } from "@/lib/api/types";
import { useT } from "@/lib/messages";
import { actionTone, problemStatusTone } from "@/lib/problems/rules";

/** How far a problem is, in a word. */
export function ProblemStatusBadge({ status }: { status: ProblemStatus }) {
  const t = useT();
  return <StatusBadge tone={problemStatusTone(status)}>{t.problemStatus[status] ?? status}</StatusBadge>;
}

/** Marks a problem IT staff should recognise when new trouble comes in. */
export function KnownIssueBadge() {
  const t = useT();
  return (
    <StatusBadge tone="info">
      <Lightbulb aria-hidden="true" className="size-3" />
      {t.problems.knownIssue}
    </StatusBadge>
  );
}

/** Where a corrective action stands: to do, late, done or given up. */
export function ActionBadge({ action }: { action: Pick<ProblemAction, "status" | "overdue"> }) {
  const t = useT();
  return (
    <StatusBadge tone={actionTone(action)}>
      {action.status === "OPEN" && action.overdue ? t.problems.actions.late : (t.problemActionStatus[action.status] ?? action.status)}
    </StatusBadge>
  );
}
