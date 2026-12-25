"use client";

import { useId, useState, type FormEvent } from "react";
import type { UseInfiniteQueryResult, InfiniteData } from "@tanstack/react-query";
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
import type { CaseTimelineEntry, Page } from "@/lib/api/types";
import { COMMENT_MAX } from "@/lib/cases/case-schema";
import { mentionIn } from "@/lib/cases/mentions";
import { useAddComment } from "@/lib/cases/queries";
import { describeEntry } from "@/lib/cases/rules";
import { formatDateTime, initials } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

type Timeline = UseInfiniteQueryResult<InfiniteData<Page<CaseTimelineEntry>>>;

/**
 * Everything that happened to a case, oldest first, each entry a sentence: who did what,
 * and when. Comments sit in between, where they were written. Below it, room to add one.
 */
export function CaseHistory({
  institutionId,
  caseId,
  timeline,
  links,
}: {
  institutionId: string;
  caseId: string;
  timeline: Timeline;
  /** Where the letters and transfers this person may open are, by their number. */
  links?: ReadonlyMap<string, string>;
}) {
  const t = useT();
  const text = t.cases.history;
  const id = useId();
  const entries = timeline.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <section aria-labelledby={`${id}-title`} className="rounded-xl border bg-card">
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
            <ol className="space-y-5" data-testid="case-history">
              {entries.map((entry) => (
                <Entry key={entry.id} entry={entry} links={links} />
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
      <CommentBox institutionId={institutionId} caseId={caseId} />
    </section>
  );
}

function Entry({ entry, links }: { entry: CaseTimelineEntry; links?: ReadonlyMap<string, string> }) {
  const t = useT();
  const line = describeEntry(entry, t);
  // An entry about a letter or a transfer starts with its number: that becomes the way to it.
  const mention = line.kind === "event" ? mentionIn(entry.type, line.note) : null;
  const href = mention ? links?.get(mention.number) : undefined;
  const when = (
    <time dateTime={entry.occurredAt} className="text-xs text-muted-foreground">
      {formatDateTime(entry.occurredAt)}
    </time>
  );

  if (line.kind === "comment") {
    const author = entry.actor?.displayName ?? t.cases.history.someone;
    return (
      <li className="flex gap-3" data-kind="comment">
        <Avatar className="mt-0.5 size-8 shrink-0" aria-hidden="true">
          <AvatarFallback className="bg-primary/10 text-xs font-medium text-primary">{initials(author)}</AvatarFallback>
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
            {mention && href ? (
              <>
                <Link
                  href={href}
                  className="rounded-sm font-medium text-foreground underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
                >
                  {mention.number}
                </Link>
                {mention.rest}
              </>
            ) : (
              line.note
            )}
          </p>
        )}
      </div>
    </li>
  );
}

/** Anyone who can see a case may comment on it, at any stage, even once it is finished. */
function CommentBox({ institutionId, caseId }: { institutionId: string; caseId: string }) {
  const t = useT();
  const text = t.cases.comment;
  const id = useId();
  const add = useAddComment(institutionId, caseId);
  const [comment, setComment] = useState("");
  const [problem, setProblem] = useState<string | null>(null);

  function submit(event?: FormEvent) {
    event?.preventDefault();
    const wanted = comment.trim();
    if (wanted.length === 0) {
      setProblem(text.required);
      return;
    }
    if (wanted.length > COMMENT_MAX) {
      setProblem(fill(text.tooLong, { max: COMMENT_MAX }));
      return;
    }
    setProblem(null);
    add.mutate(wanted, {
      onSuccess: () => {
        setComment("");
        toast.success(text.added);
      },
    });
  }

  return (
    <form onSubmit={submit} noValidate className="space-y-3 border-t bg-muted/30 p-4 sm:p-5">
      <Field data-invalid={problem ? true : undefined}>
        <FieldLabel htmlFor={`${id}-comment`}>{text.label}</FieldLabel>
        <Textarea
          id={`${id}-comment`}
          value={comment}
          onChange={(event) => {
            setComment(event.target.value);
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
          placeholder={text.placeholder}
          className="bg-card px-3"
          aria-invalid={problem ? true : undefined}
          aria-describedby={`${id}-comment-hint ${id}-comment-error`}
        />
        <FieldDescription id={`${id}-comment-hint`}>{text.hint}</FieldDescription>
        <FieldError id={`${id}-comment-error`} errors={problem ? [{ message: problem }] : undefined} />
      </Field>
      {add.isError && <Notice tone="danger">{describeError(add.error, t)}</Notice>}
      <div className="flex justify-end">
        <Button type="submit" disabled={add.isPending}>
          {add.isPending && <Spinner aria-hidden="true" />}
          {add.isPending ? text.submitting : text.submit}
        </Button>
      </div>
    </form>
  );
}
