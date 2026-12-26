"use client";

import { useState } from "react";
import { Plus, Unlink } from "lucide-react";
import { toast } from "sonner";

import { CasePicker } from "@/components/cases/case-picker";
import { CaseRefRow } from "@/components/cases/case-ref-row";
import { ConfirmDialog } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { describeError } from "@/lib/api/error-messages";
import type { Incident, LinkedCase } from "@/lib/api/types";
import { useIncidentCases, useLinkCase, useUnlinkCase } from "@/lib/incidents/queries";
import { canChange } from "@/lib/incidents/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";

/**
 * The cases that are part of an incident: what people reported about it. Adding one here
 * means whoever reported it is told what to do meanwhile and when things work again.
 */
export function IncidentCases({ item }: { item: Incident }) {
  const t = useT();
  const text = t.incidents.cases;
  const { institutionId, can } = useWorkspace();
  const cases = useIncidentCases(institutionId, item.id);
  const link = useLinkCase(institutionId);
  const unlink = useUnlinkCase(institutionId);
  const [picking, setPicking] = useState(false);
  const [removing, setRemoving] = useState<LinkedCase | null>(null);
  useCloseOnLeave(() => {
    setPicking(false);
    setRemoving(null);
  });

  const number = item.incidentNumber;
  const mayChange = can("institution.incident.manage") && canChange(item);
  const rows = cases.data ?? [];

  return (
    <>
      <DetailCard
        title={text.title}
        count={rows.length}
        testId="incident-cases"
        actions={
          mayChange ? (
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
          ) : undefined
        }
      >
        {cases.isPending ? (
          <div role="status" aria-label={t.app.loading} className="space-y-3">
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-1/2" />
          </div>
        ) : cases.isError ? (
          <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
            {text.loadFailed}
            <Button variant="outline" size="sm" className="h-8" onClick={() => void cases.refetch()}>
              {t.common.tryAgain}
            </Button>
          </p>
        ) : rows.length === 0 ? (
          <p className="text-sm leading-relaxed text-muted-foreground">{mayChange ? text.empty : text.emptyFinal}</p>
        ) : (
          <ul className="space-y-4">
            {rows.map((linked) => (
              <li key={linked.id}>
                <CaseRefRow
                  item={linked}
                  action={
                    mayChange ? (
                      <Button
                        size="sm"
                        variant="ghost"
                        className="h-8"
                        aria-label={fill(text.removeNamed, { case: linked.caseNumber })}
                        onClick={() => {
                          unlink.reset();
                          setRemoving(linked);
                        }}
                      >
                        <Unlink aria-hidden="true" />
                        {text.remove}
                      </Button>
                    ) : undefined
                  }
                />
              </li>
            ))}
          </ul>
        )}
      </DetailCard>

      <CasePicker
        open={picking}
        onClose={() => setPicking(false)}
        title={fill(text.pickTitle, { number })}
        body={text.pickBody}
        taken={(found) => (rows.some((linked) => linked.id === found.id) ? text.already : undefined)}
        busy={link.isPending}
        error={link.error ? describeError(link.error, t) : null}
        onPick={(found) =>
          link.mutate(
            { incidentId: item.id, caseId: found.id },
            {
              onSuccess: () => {
                setPicking(false);
                toast.success(fill(text.linked, { case: found.caseNumber, number }));
              },
            },
          )
        }
      />

      <ConfirmDialog
        open={removing !== null}
        onClose={() => setRemoving(null)}
        title={fill(text.removeTitle, { case: removing?.caseNumber ?? "", number })}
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
            { incidentId: item.id, caseId: was.id },
            {
              onSuccess: () => {
                setRemoving(null);
                toast.success(fill(text.removed, { case: was.caseNumber, number }));
              },
            },
          );
        }}
      >
        {text.removeBody}
      </ConfirmDialog>
    </>
  );
}
