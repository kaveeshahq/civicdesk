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
import type { Case } from "@/lib/api/types";
import { useCaseAssignees } from "@/lib/cases/queries";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useReturnFocus } from "@/lib/use-return-focus";

/** Chooses which member of IT staff looks after a case, or nobody for now. */
export function AssignDialog({
  open,
  onClose,
  item,
  pending,
  error,
  onAssign,
}: {
  open: boolean;
  onClose: () => void;
  item: Case;
  pending: boolean;
  error: unknown;
  /** Called with the membership chosen, or null for nobody. */
  onAssign: (membershipId: string | null, name: string | null) => void;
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
        {/* Mounted only while open, so every opening starts from who has the case now. */}
        {open && <Body item={item} pending={pending} error={error} onClose={onClose} onAssign={onAssign} />}
      </DialogContent>
    </Dialog>
  );
}

function Body({
  item,
  pending,
  error,
  onClose,
  onAssign,
}: {
  item: Case;
  pending: boolean;
  error: unknown;
  onClose: () => void;
  onAssign: (membershipId: string | null, name: string | null) => void;
}) {
  const t = useT();
  const text = t.cases.assign;
  const id = useId();
  const { institutionId, membership } = useWorkspace();
  const people = useCaseAssignees(institutionId);
  const [chosen, setChosen] = useState(item.assignedTo?.membershipId ?? "");

  const listed = people.data ?? [];
  // Whoever has the case now stays in the list, even if they could no longer be given one.
  const keep = item.assignedTo && !listed.some((person) => person.id === item.assignedTo?.membershipId) ? item.assignedTo : null;

  function nameOf(membershipId: string): string | null {
    return listed.find((person) => person.id === membershipId)?.displayName ?? keep?.displayName ?? null;
  }

  return (
    <form
      className="grid gap-4"
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        onAssign(chosen || null, chosen ? nameOf(chosen) : null);
      }}
    >
      <DialogHeader>
        <DialogTitle className="text-lg font-semibold text-balance">
          {fill(text.title, { number: item.caseNumber })}
        </DialogTitle>
        <DialogDescription className="leading-relaxed text-pretty">{text.body}</DialogDescription>
      </DialogHeader>

      <Field>
        <FieldLabel htmlFor={`${id}-person`}>{text.person}</FieldLabel>
        <NativeSelect
          id={`${id}-person`}
          value={chosen}
          onChange={(event) => setChosen(event.target.value)}
          disabled={people.isPending}
          autoFocus
        >
          <option value="">{text.nobody}</option>
          {keep && <option value={keep.membershipId}>{keep.displayName}</option>}
          {listed.map((person) => (
            <option key={person.id} value={person.id}>
              {person.id === membership.membershipId ? fill(text.me, { name: person.displayName }) : person.displayName}
            </option>
          ))}
        </NativeSelect>
      </Field>

      {people.isError && <Notice tone="danger">{text.loadFailed}</Notice>}
      {error ? <Notice tone="danger">{describeError(error, t)}</Notice> : null}

      <DialogFooter>
        <Button type="button" variant="outline" onClick={onClose} disabled={pending}>
          {t.common.cancel}
        </Button>
        <Button type="submit" disabled={pending || people.isPending}>
          {pending && <Spinner aria-hidden="true" />}
          {pending ? t.common.saving : text.submit}
        </Button>
      </DialogFooter>
    </form>
  );
}
