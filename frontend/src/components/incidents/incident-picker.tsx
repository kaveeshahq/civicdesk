"use client";

import { useState } from "react";

import { RecordPicker } from "@/components/record-picker";
import type { Incident } from "@/lib/api/types";
import { INCIDENT_SEARCH_MIN, useIncidentSearch } from "@/lib/incidents/queries";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/** Finds an incident by its number or a word of its title and picks it. */
export function IncidentPicker({
  open,
  onClose,
  title,
  body,
  taken,
  onPick,
  busy,
  error,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  body: string;
  /** Why an incident cannot be picked, such as "Already linked". */
  taken?: (item: Incident) => string | undefined;
  onPick: (item: Incident) => void;
  busy: boolean;
  error?: string | null;
}) {
  const t = useT();
  const { institutionId } = useWorkspace();
  const [asked, setAsked] = useState("");
  const found = useIncidentSearch(institutionId, asked, open);
  const incidents = found.data ?? [];

  return (
    <RecordPicker
      open={open}
      onClose={onClose}
      title={title}
      body={body}
      searchLabel={t.incidents.onCase.findIncident}
      placeholder={t.incidents.onCase.findIncidentPlaceholder}
      minLength={INCIDENT_SEARCH_MIN}
      words={{ ...t.picker, hint: fill(t.picker.hint, { min: INCIDENT_SEARCH_MIN }) }}
      onSearch={setAsked}
      searching={found.isFetching}
      failed={found.isError}
      choices={incidents.map((item) => ({
        id: item.id,
        title: item.title,
        meta: `${item.incidentNumber} · ${t.incidentStatus[item.status] ?? item.status}`,
        taken: taken?.(item),
      }))}
      onPick={(id) => {
        const picked = incidents.find((item) => item.id === id);
        if (picked) {
          onPick(picked);
        }
      }}
      busy={busy}
      error={error}
    />
  );
}
