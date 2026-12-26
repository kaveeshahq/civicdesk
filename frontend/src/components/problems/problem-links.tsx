"use client";

import { useState, type ReactNode } from "react";
import Link from "next/link";
import { Plus, Unlink } from "lucide-react";
import { toast } from "sonner";

import { CasePicker } from "@/components/cases/case-picker";
import { CaseRefRow } from "@/components/cases/case-ref-row";
import { ConfirmDialog } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { IncidentStatusBadge } from "@/components/incidents/incident-badges";
import { IncidentPicker } from "@/components/incidents/incident-picker";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { describeError } from "@/lib/api/error-messages";
import type { LinkedCase, LinkedIncident, Problem } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useLinkToProblem, useUnlinkFromProblem } from "@/lib/problems/queries";
import { isFinal } from "@/lib/problems/rules";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";

interface Removing {
  kind: "incidents" | "cases";
  id: string;
  /** Its number, for the question and the message afterwards. */
  what: string;
}

/**
 * The incidents and the cases a problem is behind: what made someone notice it. Linking
 * changes nothing on the incident or the case; it only gathers them here.
 */
export function ProblemLinks({
  item,
  incidents,
  cases,
  pending,
  failed,
  onRetry,
}: {
  item: Problem;
  incidents: readonly LinkedIncident[];
  cases: readonly LinkedCase[];
  pending: boolean;
  failed: boolean;
  onRetry: () => void;
}) {
  const t = useT();
  const text = t.problems.links;
  const { institutionId, can } = useWorkspace();
  const mayChange = can("institution.problem.manage") && !isFinal(item.status);
  const link = useLinkToProblem(institutionId, item.id);
  const unlink = useUnlinkFromProblem(institutionId, item.id);
  const [picking, setPicking] = useState<"incidents" | "cases" | null>(null);
  const [removing, setRemoving] = useState<Removing | null>(null);
  useCloseOnLeave(() => {
    setPicking(null);
    setRemoving(null);
  });
  const number = item.problemNumber;

  function linkOne(kind: "incidents" | "cases", id: string, what: string) {
    link.mutate(
      { kind, id },
      {
        onSuccess: () => {
          setPicking(null);
          toast.success(fill(text.linked, { what, number }));
        },
      },
    );
  }

  const addButton = (kind: "incidents" | "cases", label: string) =>
    mayChange ? (
      <Button
        size="sm"
        variant="outline"
        className="h-8"
        onClick={() => {
          link.reset();
          setPicking(kind);
        }}
      >
        <Plus aria-hidden="true" />
        {label}
      </Button>
    ) : undefined;

  const removeButton = (target: Removing) =>
    mayChange ? (
      <Button
        size="sm"
        variant="ghost"
        className="h-8"
        aria-label={fill(text.removeNamed, { what: target.what })}
        onClick={() => {
          unlink.reset();
          setRemoving(target);
        }}
      >
        <Unlink aria-hidden="true" />
        {text.remove}
      </Button>
    ) : undefined;

  function body(empty: string, rows: ReactNode[]): ReactNode {
    if (pending) {
      return (
        <div role="status" aria-label={t.app.loading} className="space-y-3">
          <Skeleton className="h-4 w-2/3" />
          <Skeleton className="h-4 w-1/2" />
        </div>
      );
    }
    if (failed) {
      return (
        <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
          {text.loadFailed}
          <Button variant="outline" size="sm" className="h-8" onClick={onRetry}>
            {t.common.tryAgain}
          </Button>
        </p>
      );
    }
    if (rows.length === 0) {
      return <p className="text-sm text-muted-foreground">{empty}</p>;
    }
    return <ul className="space-y-4">{rows}</ul>;
  }

  return (
    <>
      <DetailCard
        title={text.incidents}
        count={incidents.length}
        testId="problem-incidents"
        actions={addButton("incidents", text.addIncident)}
      >
        {body(
          text.noIncidents,
          incidents.map((incident) => (
            <li key={incident.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2" data-testid="incident-ref">
              <div className="min-w-0 space-y-1">
                <Link
                  href={routes.incident(institutionId, incident.id)}
                  className="rounded-sm text-sm font-medium break-words underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                >
                  {incident.title}
                </Link>
                <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
                  <span className="font-mono">{incident.incidentNumber}</span>
                  <IncidentStatusBadge status={incident.status} />
                  <span>{fill(text.began, { time: formatDateTime(incident.startedAt) })}</span>
                </p>
              </div>
              {removeButton({ kind: "incidents", id: incident.id, what: incident.incidentNumber })}
            </li>
          )),
        )}
      </DetailCard>

      <DetailCard title={text.cases} count={cases.length} testId="problem-cases" actions={addButton("cases", text.addCase)}>
        {body(
          text.noCases,
          cases.map((linked) => (
            <li key={linked.id}>
              <CaseRefRow item={linked} action={removeButton({ kind: "cases", id: linked.id, what: linked.caseNumber })} />
            </li>
          )),
        )}
      </DetailCard>

      {mayChange && (
        <>
          <IncidentPicker
            open={picking === "incidents"}
            onClose={() => setPicking(null)}
            title={fill(text.pickIncidentTitle, { number })}
            body={text.pickIncidentBody}
            taken={(found) =>
              incidents.some((incident) => incident.id === found.id)
                ? text.already
                : found.status === "WITHDRAWN"
                  ? text.withdrawnIncident
                  : undefined
            }
            busy={link.isPending}
            error={link.error ? describeError(link.error, t) : null}
            onPick={(found) => linkOne("incidents", found.id, found.incidentNumber)}
          />
          <CasePicker
            open={picking === "cases"}
            onClose={() => setPicking(null)}
            title={fill(text.pickCaseTitle, { number })}
            body={text.pickCaseBody}
            taken={(found) => (cases.some((linked) => linked.id === found.id) ? text.already : undefined)}
            busy={link.isPending}
            error={link.error ? describeError(link.error, t) : null}
            onPick={(found) => linkOne("cases", found.id, found.caseNumber)}
          />
          <ConfirmDialog
            open={removing !== null}
            onClose={() => setRemoving(null)}
            title={fill(text.removeTitle, { what: removing?.what ?? "", number })}
            confirmLabel={text.removeConfirm}
            busyLabel={text.removing}
            pending={unlink.isPending}
            error={unlink.error ? describeError(unlink.error, t) : null}
            onConfirm={() => {
              const was = removing;
              if (!was) {
                return;
              }
              unlink.mutate(
                { kind: was.kind, id: was.id },
                {
                  onSuccess: () => {
                    setRemoving(null);
                    toast.success(fill(text.removed, { what: was.what, number }));
                  },
                },
              );
            }}
          >
            {text.removeBody}
          </ConfirmDialog>
        </>
      )}
    </>
  );
}
