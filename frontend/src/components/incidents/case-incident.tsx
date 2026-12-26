"use client";

import { useState } from "react";
import Link from "next/link";
import { Plus, Unlink } from "lucide-react";
import { toast } from "sonner";

import { ConfirmDialog } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { IncidentIcon, IncidentStatusBadge, MajorBadge } from "@/components/incidents/incident-badges";
import { IncidentPicker } from "@/components/incidents/incident-picker";
import { Button } from "@/components/ui/button";
import { describeError } from "@/lib/api/error-messages";
import type { Case, CurrentIncident } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { useLinkCase, useUnlinkCase } from "@/lib/incidents/queries";
import { isFinal, placesOf, standing } from "@/lib/incidents/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { useNow } from "@/lib/use-now";

/**
 * The incident a case is part of, on the page of the case. Everyone who sees the case sees
 * it in short: that IT staff are dealing with the trouble as one disruption, and how that
 * stands. IT staff can make the case part of an incident here, or take it off again.
 */
export function CaseIncident({
  item,
  incident,
  failed,
  onRetry,
}: {
  item: Case;
  /** The incident the case is part of; null when it is part of none, undefined while that is not known. */
  incident: CurrentIncident | null | undefined;
  failed: boolean;
  onRetry: () => void;
}) {
  const t = useT();
  const text = t.incidents.onCase;
  const now = useNow();
  const { institutionId, can } = useWorkspace();
  const mayOpen = can("institution.incident.view");
  const mayManage = can("institution.incident.manage");
  const link = useLinkCase(institutionId);
  const unlink = useUnlinkCase(institutionId);
  const [picking, setPicking] = useState(false);
  const [removing, setRemoving] = useState(false);
  useCloseOnLeave(() => {
    setPicking(false);
    setRemoving(false);
  });

  if (failed && incident === undefined) {
    return (
      <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
        {text.loadFailed}
        <Button variant="outline" size="sm" className="h-8" onClick={onRetry}>
          {t.common.tryAgain}
        </Button>
      </p>
    );
  }
  // Somebody who only follows the case is not shown an empty box about incidents.
  if (incident === undefined || (incident === null && !mayManage)) {
    return null;
  }

  const places = incident ? placesOf(incident) : "";
  const title = incident ? <span className="text-sm font-medium break-words">{incident.title}</span> : null;

  return (
    <>
      <DetailCard
        title={text.title}
        testId="case-incident"
        actions={
          mayManage && incident === null ? (
            <Button
              size="sm"
              variant="outline"
              className="h-8"
              onClick={() => {
                link.reset();
                setPicking(true);
              }}
            >
              <Plus aria-hidden="true" />
              {text.add}
            </Button>
          ) : mayManage && incident && !isFinal(incident.status) ? (
            <Button
              size="sm"
              variant="ghost"
              className="h-8"
              onClick={() => {
                unlink.reset();
                setRemoving(true);
              }}
            >
              <Unlink aria-hidden="true" />
              {text.remove}
            </Button>
          ) : undefined
        }
      >
        {incident ? (
          <div className="flex items-start gap-3">
            <IncidentIcon category={incident.category} className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
            <div className="min-w-0 flex-1 space-y-1">
              <p className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                {mayOpen ? (
                  <Link
                    href={routes.incident(institutionId, incident.id)}
                    className="min-w-0 rounded-sm underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                  >
                    {title}
                  </Link>
                ) : (
                  title
                )}
                <span className="flex flex-wrap items-center gap-1.5">
                  {incident.major && <MajorBadge short />}
                  <IncidentStatusBadge status={incident.status} />
                </span>
              </p>
              <p className="text-sm break-words" data-testid="case-incident-standing">
                {standing(incident, now, { ...t.incidents.standing, duration: t.duration })}
                {places && (
                  <>
                    <span aria-hidden="true"> · </span>
                    {places}
                  </>
                )}
              </p>
              <p className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
                <span className="font-mono">{incident.incidentNumber}</span>
                <span aria-hidden="true">·</span>
                <span>{fill(t.incidents.row.since, { time: formatDateTime(incident.startedAt) })}</span>
              </p>
              {!mayOpen && <p className="pt-1 text-sm leading-relaxed text-muted-foreground">{text.body}</p>}
            </div>
          </div>
        ) : (
          <p className="text-sm leading-relaxed text-muted-foreground">{text.addHint}</p>
        )}
      </DetailCard>

      {mayManage && (
        <>
          <IncidentPicker
            open={picking}
            onClose={() => setPicking(false)}
            title={fill(text.pickTitle, { case: item.caseNumber })}
            body={text.pickBody}
            taken={(found) => (isFinal(found.status) ? text.finished : undefined)}
            busy={link.isPending}
            error={link.error ? describeError(link.error, t) : null}
            onPick={(found) =>
              link.mutate(
                { incidentId: found.id, caseId: item.id },
                {
                  onSuccess: () => {
                    setPicking(false);
                    toast.success(fill(t.incidents.cases.linked, { case: item.caseNumber, number: found.incidentNumber }));
                  },
                },
              )
            }
          />
          <ConfirmDialog
            open={removing}
            onClose={() => setRemoving(false)}
            title={fill(t.incidents.cases.removeTitle, { case: item.caseNumber, number: incident?.incidentNumber ?? "" })}
            confirmLabel={t.incidents.cases.removeConfirm}
            busyLabel={t.incidents.cases.removing}
            pending={unlink.isPending}
            error={unlink.error ? describeError(unlink.error, t) : null}
            onConfirm={() => {
              if (!incident) {
                return;
              }
              const was = incident.incidentNumber;
              unlink.mutate(
                { incidentId: incident.id, caseId: item.id },
                {
                  onSuccess: () => {
                    setRemoving(false);
                    toast.success(fill(t.incidents.cases.removed, { case: item.caseNumber, number: was }));
                  },
                },
              );
            }}
          >
            {t.incidents.cases.removeBody}
          </ConfirmDialog>
        </>
      )}
    </>
  );
}
