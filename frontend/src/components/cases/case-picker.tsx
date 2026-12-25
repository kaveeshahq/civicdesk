"use client";

import { useState } from "react";

import { RecordPicker } from "@/components/record-picker";
import type { Case } from "@/lib/api/types";
import { CASE_SEARCH_MIN, useCaseSearch } from "@/lib/cases/queries";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/** Finds a case by its number or a word of its title and picks it: the case a letter or a transfer is about. */
export function CasePicker({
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
  /** Why a case cannot be picked, such as "Already linked". */
  taken?: (item: Case) => string | undefined;
  onPick: (item: Case) => void;
  busy: boolean;
  error?: string | null;
}) {
  const t = useT();
  const { institutionId } = useWorkspace();
  const [asked, setAsked] = useState("");
  const found = useCaseSearch(institutionId, asked, open);
  const cases = found.data ?? [];

  return (
    <RecordPicker
      open={open}
      onClose={onClose}
      title={title}
      body={body}
      searchLabel={t.picker.findCase}
      placeholder={t.picker.findCasePlaceholder}
      minLength={CASE_SEARCH_MIN}
      words={{ ...t.picker, hint: fill(t.picker.hint, { min: CASE_SEARCH_MIN }) }}
      onSearch={setAsked}
      searching={found.isFetching}
      failed={found.isError}
      choices={cases.map((item) => ({
        id: item.id,
        title: item.title,
        meta: `${item.caseNumber} · ${t.caseStatus[item.status] ?? item.status}`,
        taken: taken?.(item),
      }))}
      onPick={(id) => {
        const picked = cases.find((item) => item.id === id);
        if (picked) {
          onPick(picked);
        }
      }}
      busy={busy}
      error={error}
    />
  );
}
