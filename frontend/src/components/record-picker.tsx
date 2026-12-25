"use client";

import { useEffect, useId, useState, type ReactNode } from "react";
import { Search } from "lucide-react";

import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { useT } from "@/lib/messages";
import { useReturnFocus } from "@/lib/use-return-focus";

const WAIT_MS = 300;

export interface PickerChoice {
  id: string;
  /** What it is, in a line: the title of a case, the subject of a letter. */
  title: string;
  /** Its number and whatever else tells it apart. */
  meta: ReactNode;
  /** Why it cannot be picked, such as "Already linked". Shown in place of being clickable. */
  taken?: string;
}

/**
 * Finds one record by typing a few letters and picks it: the case a letter is about, the
 * letter that belongs to a case. The caller does the searching; this asks and shows.
 */
export function RecordPicker({
  open,
  onClose,
  title,
  body,
  searchLabel,
  placeholder,
  minLength,
  words,
  onSearch,
  searching,
  failed,
  choices,
  onPick,
  busy,
  error,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  body: string;
  searchLabel: string;
  placeholder: string;
  /** How many characters it takes before anything is looked up. */
  minLength: number;
  words: { hint: string; searching: string; none: string; failed: string };
  /** Called a moment after the person stops typing, with what they typed. Pass a function that stays the same. */
  onSearch: (text: string) => void;
  searching: boolean;
  failed: boolean;
  /** What was found for the text last asked for. */
  choices: readonly PickerChoice[];
  onPick: (id: string) => void;
  /** A pick is being saved. */
  busy: boolean;
  /** Why the pick could not be saved, if it could not. */
  error?: string | null;
}) {
  const focus = useReturnFocus();
  return (
    <Dialog open={open} onOpenChange={(next) => !next && !busy && onClose()}>
      <DialogContent
        showCloseButton={false}
        className="data-closed:animate-none sm:max-w-lg"
        onInteractOutside={(event) => event.preventDefault()}
        {...focus}
      >
        {/* Mounted only while open, so every opening starts with an empty search. */}
        {open && (
          <Body
            onClose={onClose}
            title={title}
            body={body}
            searchLabel={searchLabel}
            placeholder={placeholder}
            minLength={minLength}
            words={words}
            onSearch={onSearch}
            searching={searching}
            failed={failed}
            choices={choices}
            onPick={onPick}
            busy={busy}
            error={error}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

function Body({
  onClose,
  title,
  body,
  searchLabel,
  placeholder,
  minLength,
  words,
  onSearch,
  searching,
  failed,
  choices,
  onPick,
  busy,
  error,
}: Omit<Parameters<typeof RecordPicker>[0], "open">) {
  const t = useT();
  const id = useId();
  const [text, setText] = useState("");
  const [asked, setAsked] = useState("");

  function ask(wanted: string) {
    setAsked(wanted);
    onSearch(wanted);
  }
  // A moment after the typing stops, so that not every letter is a request.
  useEffect(() => {
    const timer = setTimeout(() => {
      setAsked(text.trim());
      onSearch(text.trim());
    }, WAIT_MS);
    return () => clearTimeout(timer);
  }, [text, onSearch]);

  const enough = asked.length >= minLength;
  const status = !enough
    ? text.trim().length > 0
      ? words.hint
      : null
    : searching
      ? words.searching
      : failed
        ? words.failed
        : choices.length === 0
          ? words.none
          : null;

  return (
    <div className="grid gap-4">
      <DialogHeader>
        <DialogTitle className="text-lg font-semibold text-balance">{title}</DialogTitle>
        <DialogDescription className="leading-relaxed text-pretty">{body}</DialogDescription>
      </DialogHeader>

      <div className="space-y-2">
        <label htmlFor={`${id}-search`} className="text-sm font-medium">
          {searchLabel}
        </label>
        <div className="relative">
          <Search
            aria-hidden="true"
            className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground"
          />
          <Input
            id={`${id}-search`}
            type="search"
            value={text}
            onChange={(event) => setText(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                event.preventDefault();
                ask(text.trim());
              }
            }}
            placeholder={placeholder}
            maxLength={100}
            autoComplete="off"
            autoFocus
            enterKeyHint="search"
            aria-describedby={`${id}-status`}
            className="pl-9 [&::-webkit-search-cancel-button]:hidden"
          />
        </div>
        <p id={`${id}-status`} role="status" className="text-sm text-muted-foreground empty:hidden">
          {status}
        </p>
        {enough && choices.length > 0 && (
          <ul aria-label={searchLabel} className="max-h-72 space-y-2 overflow-y-auto pr-1">
            {choices.map((choice) => (
              <li key={choice.id}>
                {choice.taken ? (
                  <div className="rounded-lg border bg-muted/40 p-3">
                    <p className="text-sm font-medium break-words text-muted-foreground">{choice.title}</p>
                    <p className="text-xs text-muted-foreground">
                      {choice.meta}
                      <span aria-hidden="true"> · </span>
                      {choice.taken}
                    </p>
                  </div>
                ) : (
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => onPick(choice.id)}
                    className="block w-full rounded-lg border bg-card p-3 text-left outline-none hover:border-primary/40 hover:bg-primary/5 focus-visible:ring-3 focus-visible:ring-ring/50 disabled:opacity-60"
                  >
                    <span className="block text-sm font-medium break-words">{choice.title}</span>
                    <span className="block text-xs text-muted-foreground">{choice.meta}</span>
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>

      {error && <Notice tone="danger">{error}</Notice>}

      <DialogFooter>
        <Button variant="outline" disabled={busy} onClick={onClose}>
          {t.common.cancel}
        </Button>
      </DialogFooter>
    </div>
  );
}
