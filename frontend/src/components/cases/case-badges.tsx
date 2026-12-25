"use client";

import { StatusBadge } from "@/components/status-badge";
import type { CasePriority, CaseStatus } from "@/lib/api/types";
import { priorityTone, statusTone } from "@/lib/cases/rules";
import { useT } from "@/lib/messages";

/** The stage a case is in, in a word. */
export function CaseStatusBadge({ status }: { status: CaseStatus }) {
  const t = useT();
  return <StatusBadge tone={statusTone(status)}>{t.caseStatus[status] ?? status}</StatusBadge>;
}

/** Shown only when the priority stands out: most cases are normal, and say nothing. */
export function CasePriorityBadge({ priority }: { priority: CasePriority }) {
  const t = useT();
  const tone = priorityTone(priority);
  if (!tone) {
    return null;
  }
  return <StatusBadge tone={tone}>{t.casePriorityBadge[priority] ?? priority}</StatusBadge>;
}
