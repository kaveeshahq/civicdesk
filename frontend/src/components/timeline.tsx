"use client";

import { useId, useState, type FormEvent } from "react";
import type { InfiniteData, UseInfiniteQueryResult } from "@tanstack/react-query";
import Link from "next/link";
import { toast } from "sonner";

import { Notice } from "@/components/notice";
import { ErrorState } from "@/components/states/error-state";
import { Avatar, AvatarFallback } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Field, FieldDescription, FieldError, FieldLabel } from "@/components/ui/field";
import { Skeleton } from "@/components/ui/skeleton";
import { Spinner } from "@/components/ui/spinner";
import { Textarea } from "@/components/ui/textarea";
import { describeError } from "@/lib/api/error-messages";
import type { ActivityEntry, Page } from "@/lib/api/types";
import { formatDateTime, initials, withFriendlyAmounts, withFriendlyDays } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { describeActivity, numberIn, type TimelineWords } from "@/lib/timeline";

type Entries = UseInfiniteQueryResult<InfiniteData<Page<ActivityEntry>>>;

/** What adding an update needs: the saving itself is the caller's. */
export interface UpdateBox {
  placeholder: string;
  max: number;
  pending: boolean;
  error: unknown;
  add: (text: string, done: () => void) => void;
}

/**
 * Everything that happened to an incident or a problem, oldest first, each entry a sentence:
 * who did what, and when. Updates sit in between, where they were written. Below it, room
 * to add one, for as long as the record can still be worked on.
 */
export function Timeline({
  timeline,
  words,
  links,
  update,
}: {
  timeline: Entries;
  /** The sentences of this kind of record. */
  words: Pick<TimelineWords, "types" | "moves">;
  /** Where the cases and incidents the entries name are, by their number. */
  links?: ReadonlyMap<string, string>;
  /** Left out once nothing more can be added. */
  update?: UpdateBox | null;
}) {
  const t = useT();
  const text = t.timeline;
  const id = useId();
  const entries = timeline.data?.pages.flatMap((page) => page.content) ?? [];
  const all: TimelineWords = { ...words, someone: text.someone, unknown: text.unknown };

  return (
    <section aria-labelledby={`${id}-title`} className="overflow-hidden rounded-xl border bg-card">
      <h2 id={`${id}-title`} className="border-b px-4 py-3 text-base font-semibold sm:px-5">
        {text.title}
      </h2>
      <div className="p-4 sm:p-5">
        {timeline.isPending ? (
          <div role="status" aria-label={t.app.loading} className="space-y-4">
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-1/2" />
            <Skeleton className="h-4 w-3/5" />
          </div>
        ) : timeline.isError && entries.length === 0 ? (
          <ErrorState
            className="border-0 py-6"
            title={text.loadFailed}
            error={timeline.error}
            onRetry={() => void timeline.refetch()}
            retrying={timeline.isFetching}
          />
        ) : (
          <>
            <ol className="space-y-5" data-testid="timeline">
              {entries.map((entry) => (
                <Entry key={entry.id} entry={entry} words={all} links={links} />
              ))}
            </ol>
            {timeline.hasNextPage && (
              <Button
                variant="outline"
                className="mt-5"
                disabled={timeline.isFetchingNextPage}
                onClick={() => void timeline.fetchNextPage()}
              >
                {timeline.isFetchingNextPage && <Spinner aria-hidden="true" />}
                {timeline.isFetchingNextPage ? t.common.loadingMore : text.showMore}
              </Button>
            )}
          </>
        )}
      </div>
      {update && <AddUpdate update={update} />}
    </section>
  );
}

function Entry({
  entry,
  words,
  links,
}: {
  entry: ActivityEntry;
  words: TimelineWords;
  links?: ReadonlyMap<string, string>;
}) {
  const line = describeActivity(entry, words);
  const named = line.kind === "event" ? numberIn(entry.type, line.note) : null;
  const href = named ? links?.get(named.number) : undefined;
  const when = (
    <time dateTime={entry.occurredAt} className="text-xs text-muted-foreground">
      {formatDateTime(entry.occurredAt)}
    </time>
  );

  if (line.kind === "update") {
    return (
      <li className="flex gap-3" data-kind="update">
        <Avatar className="mt-0.5 size-8 shrink-0" aria-hidden="true">
          <AvatarFallback className="bg-primary/10 text-xs font-medium text-primary">
            {initials(line.sentence)}
          </AvatarFallback>
        </Avatar>
        <div className="min-w-0 flex-1 rounded-lg border bg-muted/40 px-3 py-2.5">
          <p className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
            <span className="text-sm font-medium">{line.sentence}</span>
            {when}
          </p>
          <p className="mt-1 text-sm leading-relaxed break-words whitespace-pre-wrap">{line.note}</p>
        </div>
      </li>
    );
  }
  return (
    <li className="flex gap-3" data-kind="event">
      <span aria-hidden="true" className="flex w-8 shrink-0 justify-center pt-1.5">
        <span className="size-2 rounded-full bg-primary/50" />
      </span>
      <div className="min-w-0 flex-1 space-y-1">
        <p className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
          <span className="text-sm">{line.sentence}</span>
          {when}
        </p>
        {line.note && (
          <p className="border-l-2 border-border pl-3 text-sm leading-relaxed break-words whitespace-pre-wrap text-muted-foreground">
            {named && href ? (
              <>
                <Link
                  href={href}
                  className="rounded-sm font-medium text-foreground underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
                >
                  {named.number}
                </Link>
                {named.rest}
              </>
            ) : (
              // The backend writes days as 2026-12-19 and amounts as Rs 12,500.00: shown the way
              // the rest of the app writes them.
              withFriendlyAmounts(withFriendlyDays(line.note))
            )}
          </p>
        )}
      </div>
    </li>
  );
}

function AddUpdate({ update }: { update: UpdateBox }) {
  const t = useT();
  const text = t.timeline.update;
  const id = useId();
  const [written, setWritten] = useState("");
  const [problem, setProblem] = useState<string | null>(null);

  function submit(event?: FormEvent) {
    event?.preventDefault();
    const wanted = written.trim();
    if (wanted.length === 0) {
      setProblem(text.required);
      return;
    }
    if (wanted.length > update.max) {
      setProblem(fill(text.tooLong, { max: update.max }));
      return;
    }
    setProblem(null);
    update.add(wanted, () => {
      setWritten("");
      toast.success(text.added);
    });
  }

  return (
    <form onSubmit={submit} noValidate className="space-y-3 border-t bg-muted/30 p-4 sm:p-5">
      <Field data-invalid={problem ? true : undefined}>
        <FieldLabel htmlFor={`${id}-update`}>{text.label}</FieldLabel>
        <Textarea
          id={`${id}-update`}
          value={written}
          onChange={(event) => {
            setWritten(event.target.value);
            if (problem) {
              setProblem(null);
            }
          }}
          onKeyDown={(event) => {
            if (event.key === "Enter" && (event.ctrlKey || event.metaKey)) {
              submit();
            }
          }}
          rows={3}
          placeholder={update.placeholder}
          className="bg-card px-3"
          aria-invalid={problem ? true : undefined}
          aria-describedby={`${id}-update-hint ${id}-update-error`}
        />
        <FieldDescription id={`${id}-update-hint`}>{text.hint}</FieldDescription>
        <FieldError id={`${id}-update-error`} errors={problem ? [{ message: problem }] : undefined} />
      </Field>
      {update.error ? <Notice tone="danger">{describeError(update.error, t)}</Notice> : null}
      <div className="flex justify-end">
        <Button type="submit" disabled={update.pending}>
          {update.pending && <Spinner aria-hidden="true" />}
          {update.pending ? text.submitting : text.submit}
        </Button>
      </div>
    </form>
  );
}
