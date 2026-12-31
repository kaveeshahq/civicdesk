"use client";

import { useId } from "react";

import { Input } from "@/components/ui/input";
import { readDay } from "@/lib/list-params";

/**
 * The two days a log is narrowed to. Either may be left empty. When they are the wrong way
 * round, the fields say so and the caller asks for nothing.
 */
export function PeriodFields({
  from,
  to,
  onChange,
  words,
  wrong,
}: {
  from: string | null;
  to: string | null;
  onChange: (days: { from?: string | null; to?: string | null }) => void;
  words: { from: string; to: string; wrong: string };
  /** The last day is before the first. */
  wrong: boolean;
}) {
  const id = useId();
  return (
    <>
      <label className="flex flex-col gap-1 text-xs font-medium text-muted-foreground">
        <span>{words.from}</span>
        <Input
          type="date"
          value={from ?? ""}
          aria-invalid={wrong ? true : undefined}
          aria-describedby={wrong ? `${id}-wrong` : undefined}
          onChange={(event) => onChange({ from: readDay(event.target.value) })}
          className="h-10 w-full bg-card text-foreground sm:w-40"
        />
      </label>
      <label className="flex flex-col gap-1 text-xs font-medium text-muted-foreground">
        <span>{words.to}</span>
        <Input
          type="date"
          value={to ?? ""}
          aria-invalid={wrong ? true : undefined}
          aria-describedby={wrong ? `${id}-wrong` : undefined}
          onChange={(event) => onChange({ to: readDay(event.target.value) })}
          className="h-10 w-full bg-card text-foreground sm:w-40"
        />
      </label>
      {wrong && (
        <p id={`${id}-wrong`} role="alert" className="basis-full text-xs font-medium text-destructive">
          {words.wrong}
        </p>
      )}
    </>
  );
}
