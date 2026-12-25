"use client";

import { useState } from "react";

import { RecordPicker } from "@/components/record-picker";
import type { Letter } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { LETTER_SEARCH_MIN, useLetterSearch } from "@/lib/letters/queries";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/** Finds a letter in the register and picks it: the letter that belongs to a case. */
export function LetterPicker({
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
  /** Why a letter cannot be picked, such as "Already linked". */
  taken?: (item: Letter) => string | undefined;
  onPick: (item: Letter) => void;
  busy: boolean;
  error?: string | null;
}) {
  const t = useT();
  const { institutionId } = useWorkspace();
  const [asked, setAsked] = useState("");
  const found = useLetterSearch(institutionId, asked, open);
  const letters = found.data ?? [];

  return (
    <RecordPicker
      open={open}
      onClose={onClose}
      title={title}
      body={body}
      searchLabel={t.picker.findLetter}
      placeholder={t.picker.findLetterPlaceholder}
      minLength={LETTER_SEARCH_MIN}
      words={{ ...t.picker, hint: fill(t.picker.hint, { min: LETTER_SEARCH_MIN }) }}
      onSearch={setAsked}
      searching={found.isFetching}
      failed={found.isError}
      choices={letters.map((item) => ({
        id: item.id,
        title: item.subject,
        meta: [
          item.registerNumber,
          fill(item.direction === "INCOMING" ? t.letters.row.from : t.letters.row.to, { name: item.correspondent }),
          fill(t.letters.row.dated, { date: formatDay(item.letterDate) }),
        ].join(" · "),
        taken: taken?.(item),
      }))}
      onPick={(id) => {
        const picked = letters.find((item) => item.id === id);
        if (picked) {
          onPick(picked);
        }
      }}
      busy={busy}
      error={error}
    />
  );
}
