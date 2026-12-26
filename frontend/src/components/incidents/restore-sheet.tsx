"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { Incident } from "@/lib/api/types";
import { formatDateTime, toMoment } from "@/lib/format";
import { useMoveIncident } from "@/lib/incidents/queries";
import {
  NOTE_MAX,
  RESOLUTION_MAX,
  restoredAtToSend,
  restoreSchema,
  type RestoreValues,
} from "@/lib/incidents/schema";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/**
 * Records that things work again: by a workaround, or for good. It asks what helped and
 * since when. The moment starts as now, because that is when most people record it.
 */
export function RestoreSheet({
  open,
  onClose,
  item,
  kind,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  item: Incident;
  kind: "workaround" | "resolve";
  onSaved: (saved: Incident) => void;
}) {
  const t = useT();
  const r = t.incidents.restore;
  const { institutionId } = useWorkspace();
  const move = useMoveIncident(institutionId, item.id);
  // What the form asks is fixed when it opens: the incident moves on under it once it is saved.
  const [start] = useState(() => ({
    startedAt: item.startedAt,
    // An incident that was worked around has worked since then, not since now.
    worksSince: kind === "resolve" && item.status === "MITIGATED" ? item.restoredAt : null,
    number: item.incidentNumber,
  }));
  const askWhen = start.worksSince === null;
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<RestoreValues>({
    resolver: zodResolver(restoreSchema(t, kind, start.startedAt, askWhen)),
    defaultValues: { words: "", restoredAt: toMoment(new Date()) },
  });
  const { errors, isDirty, dirtyFields } = form.formState;

  function failed(error: unknown) {
    if (isApiError(error, "incident.time-in-future") || isApiError(error, "incident.restored-before-started")) {
      form.setError("restoredAt", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
      return;
    }
    setFormError(describeError(error, t));
  }

  function submit(values: RestoreValues) {
    setFormError(null);
    const restoredAt = askWhen
      ? restoredAtToSend(values.restoredAt, Boolean(dirtyFields.restoredAt), start.startedAt)
      : undefined;
    move.mutate(
      kind === "workaround"
        ? { status: "MITIGATED", note: values.words, restoredAt }
        : { status: "RESOLVED", resolution: values.words, restoredAt },
      { onSuccess: onSaved, onError: failed },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(kind === "workaround" ? r.workaroundTitle : r.resolveTitle, { number: start.number })}
      description={kind === "workaround" ? r.workaroundBody : r.resolveBody}
      dirty={isDirty}
      busy={move.isPending}
      error={formError}
      submitLabel={kind === "workaround" ? r.submitWorkaround : r.submitResolve}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextareaField
          label={kind === "workaround" ? r.workaround : r.resolution}
          placeholder={kind === "workaround" ? r.workaroundPlaceholder : r.resolutionPlaceholder}
          rows={4}
          maxLength={kind === "workaround" ? NOTE_MAX : RESOLUTION_MAX}
          autoFocus
          error={errors.words?.message}
          {...form.register("words")}
        />
        {askWhen ? (
          <TextField
            type="datetime-local"
            label={r.when}
            hint={r.whenHint}
            error={errors.restoredAt?.message}
            className="w-full sm:w-64"
            {...form.register("restoredAt")}
          />
        ) : (
          <p className="rounded-lg border bg-muted/40 px-3 py-2.5 text-sm leading-relaxed">
            {fill(r.whenKnown, { time: formatDateTime(start.worksSince ?? "") })}
          </p>
        )}
      </FieldGroup>
    </FormSheet>
  );
}
