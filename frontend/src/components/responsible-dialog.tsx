"use client";

import { useId, useState } from "react";

import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Field, FieldLabel } from "@/components/ui/field";
import { NativeSelect } from "@/components/ui/native-select";
import { Spinner } from "@/components/ui/spinner";
import { describeError } from "@/lib/api/error-messages";
import type { PersonRef } from "@/lib/api/types";
import { useCaseAssignees } from "@/lib/cases/queries";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useReturnFocus } from "@/lib/use-return-focus";

/**
 * Chooses which member of IT staff is responsible for an incident or a problem. Unlike a
 * case, these are never given to nobody.
 */
export function ResponsibleDialog({
  open,
  onClose,
  title,
  body,
  current,
  pending,
  error,
  onChoose,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  body: string;
  /** Who is responsible now. */
  current: PersonRef | null;
  pending: boolean;
  error: unknown;
  onChoose: (membershipId: string, name: string) => void;
}) {
  const focus = useReturnFocus();
  return (
    <Dialog open={open} onOpenChange={(next) => !next && !pending && onClose()}>
      <DialogContent
        showCloseButton={false}
        className="data-closed:animate-none sm:max-w-md"
        onInteractOutside={(event) => event.preventDefault()}
        {...focus}
      >
        {/* Mounted only while open, so every opening starts from who is responsible now. */}
        {open && (
          <Body title={title} body={body} current={current} pending={pending} error={error} onClose={onClose} onChoose={onChoose} />
        )}
      </DialogContent>
    </Dialog>
  );
}

function Body({
  title,
  body,
  current,
  pending,
  error,
  onClose,
  onChoose,
}: {
  title: string;
  body: string;
  current: PersonRef | null;
  pending: boolean;
  error: unknown;
  onClose: () => void;
  onChoose: (membershipId: string, name: string) => void;
}) {
  const t = useT();
  const text = t.responsible;
  const id = useId();
  const { institutionId, membership } = useWorkspace();
  // Those who may handle incidents and problems are those who may work on cases.
  const people = useCaseAssignees(institutionId);
  const [chosen, setChosen] = useState(current?.membershipId ?? "");
  const [unchanged, setUnchanged] = useState(false);

  const listed = people.data ?? [];
  // Whoever is responsible now stays in the list, even if they could no longer be chosen.
  const keep = current && !listed.some((person) => person.id === current.membershipId) ? current : null;
  const nameOf = (membershipId: string) =>
    listed.find((person) => person.id === membershipId)?.displayName ?? keep?.displayName ?? "";

  return (
    <form
      className="grid gap-4"
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        if (!chosen) {
          return;
        }
        if (chosen === current?.membershipId) {
          setUnchanged(true);
          return;
        }
        onChoose(chosen, nameOf(chosen));
      }}
    >
      <DialogHeader>
        <DialogTitle className="text-lg font-semibold text-balance">{title}</DialogTitle>
        <DialogDescription className="leading-relaxed text-pretty">{body}</DialogDescription>
      </DialogHeader>

      <Field>
        <FieldLabel htmlFor={`${id}-person`}>{text.person}</FieldLabel>
        <NativeSelect
          id={`${id}-person`}
          value={chosen}
          onChange={(event) => {
            setChosen(event.target.value);
            setUnchanged(false);
          }}
          disabled={people.isPending}
          autoFocus
        >
          <option value="" disabled>
            {text.choose}
          </option>
          {keep && <option value={keep.membershipId}>{keep.displayName}</option>}
          {listed.map((person) => (
            <option key={person.id} value={person.id}>
              {person.id === membership.membershipId ? fill(text.me, { name: person.displayName }) : person.displayName}
            </option>
          ))}
        </NativeSelect>
      </Field>

      {unchanged && <Notice>{fill(text.unchanged, { name: nameOf(chosen) })}</Notice>}
      {people.isError && <Notice tone="danger">{text.loadFailed}</Notice>}
      {error ? <Notice tone="danger">{describeError(error, t)}</Notice> : null}

      <DialogFooter>
        <Button type="button" variant="outline" onClick={onClose} disabled={pending}>
          {t.common.cancel}
        </Button>
        <Button type="submit" disabled={pending || people.isPending || !chosen}>
          {pending && <Spinner aria-hidden="true" />}
          {pending ? t.common.saving : text.submit}
        </Button>
      </DialogFooter>
    </form>
  );
}
