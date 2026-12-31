"use client";

import { useId, useState, type ReactNode } from "react";

import { Notice } from "@/components/notice";
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Field, FieldDescription, FieldError, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { Spinner } from "@/components/ui/spinner";
import { Textarea } from "@/components/ui/textarea";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useReturnFocus } from "@/lib/use-return-focus";

export const REASON_MAX = 500;

/** What the question asks the person to write, if anything. */
export interface ConfirmWords {
  label: string;
  hint?: string;
  /** Asked for but not insisted on: a remark, as against a reason. */
  optional?: boolean;
  /** The longest text accepted; 500 unless said otherwise. */
  max?: number;
  /** Said when it is left empty, in place of the usual "please say why". */
  requiredMessage?: string;
  /** What the field starts with, for changing something that was written before. */
  initial?: string;
  placeholder?: string;
}

/** Whether what was typed is the word asked for. Capitals and spaces around it do not matter. */
export function matchesConfirmText(typed: string, expected: string): boolean {
  return typed.trim().toUpperCase() === expected.trim().toUpperCase();
}

/**
 * Asks before something that matters is done, in plain words: what will happen, and what
 * will not. It stays open while the action runs, and if the action fails it says why
 * instead of vanishing.
 */
export function ConfirmDialog({
  open,
  onClose,
  title,
  children,
  confirmLabel,
  dismissLabel,
  busyLabel,
  destructive = false,
  pending,
  error,
  reason,
  typeToConfirm,
  onConfirm,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  /** What will happen, said plainly. */
  children: ReactNode;
  confirmLabel: string;
  /**
   * What the way out is called, when "Cancel" would be read as the thing being asked about:
   * next to "Cancel the request" it is "Keep the request".
   */
  dismissLabel?: string;
  busyLabel: string;
  destructive?: boolean;
  pending: boolean;
  /** Why the action failed, if it did. */
  error?: string | null;
  /** Asks for a reason, which is required unless it says otherwise. */
  reason?: ConfirmWords;
  /** For what cannot be undone: the person types this word to show they mean it. */
  typeToConfirm?: string;
  onConfirm: (reason: string) => void;
}) {
  const focus = useReturnFocus();
  return (
    <AlertDialog open={open} onOpenChange={(next) => !next && !pending && onClose()}>
      <AlertDialogContent
        className="data-[size=default]:max-w-[calc(100%-2rem)] data-closed:animate-none data-[size=default]:sm:max-w-md"
        {...focus}
      >
        {/* Mounted only while open, so every opening starts with empty fields. */}
        {open && (
          <Body
            title={title}
            confirmLabel={confirmLabel}
            dismissLabel={dismissLabel}
            busyLabel={busyLabel}
            destructive={destructive}
            pending={pending}
            error={error}
            reason={reason}
            typeToConfirm={typeToConfirm}
            onConfirm={onConfirm}
          >
            {children}
          </Body>
        )}
      </AlertDialogContent>
    </AlertDialog>
  );
}

function Body({
  title,
  children,
  confirmLabel,
  dismissLabel,
  busyLabel,
  destructive,
  pending,
  error,
  reason,
  typeToConfirm,
  onConfirm,
}: {
  title: string;
  children: ReactNode;
  confirmLabel: string;
  dismissLabel?: string;
  busyLabel: string;
  destructive: boolean;
  pending: boolean;
  error?: string | null;
  reason?: ConfirmWords;
  typeToConfirm?: string;
  onConfirm: (reason: string) => void;
}) {
  const t = useT();
  const id = useId();
  const [reasonText, setReasonText] = useState(reason?.initial ?? "");
  const reasonMax = reason?.max ?? REASON_MAX;
  const [typed, setTyped] = useState("");
  const [tried, setTried] = useState(false);

  const reasonError = !reason
    ? null
    : reasonText.trim().length === 0
      ? reason.optional
        ? null
        : (reason.requiredMessage ?? t.common.reasonRequired)
      : reasonText.trim().length > reasonMax
        ? fill(t.common.reasonTooLong, { max: reasonMax })
        : null;
  const typedError =
    typeToConfirm && !matchesConfirmText(typed, typeToConfirm)
      ? fill(t.common.typeToConfirmMismatch, { text: typeToConfirm })
      : null;

  function confirm() {
    setTried(true);
    if (!reasonError && !typedError) {
      onConfirm(reasonText.trim());
    }
  }

  return (
    <form
      className="grid gap-4"
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        confirm();
      }}
    >
      <AlertDialogHeader className="place-items-start text-left">
        <AlertDialogTitle className="text-balance">{title}</AlertDialogTitle>
        <AlertDialogDescription className="leading-relaxed text-pretty">{children}</AlertDialogDescription>
      </AlertDialogHeader>

      {reason && (
        <Field data-invalid={tried && reasonError ? true : undefined}>
          <FieldLabel htmlFor={`${id}-reason`}>
            <span>
              {reason.label}
              {reason.optional && <span className="font-normal text-muted-foreground"> ({t.common.optional})</span>}
            </span>
          </FieldLabel>
          <Textarea
            id={`${id}-reason`}
            value={reasonText}
            onChange={(event) => setReasonText(event.target.value)}
            rows={3}
            placeholder={reason.placeholder}
            autoFocus
            className="bg-card px-3"
            aria-invalid={tried && reasonError ? true : undefined}
            aria-describedby={`${id}-reason-hint ${id}-reason-error`}
          />
          {reason.hint && <FieldDescription id={`${id}-reason-hint`}>{reason.hint}</FieldDescription>}
          <FieldError id={`${id}-reason-error`} errors={tried && reasonError ? [{ message: reasonError }] : undefined} />
        </Field>
      )}

      {typeToConfirm && (
        <Field data-invalid={tried && typedError ? true : undefined}>
          <FieldLabel htmlFor={`${id}-typed`}>{fill(t.common.typeToConfirm, { text: typeToConfirm })}</FieldLabel>
          <Input
            id={`${id}-typed`}
            value={typed}
            onChange={(event) => setTyped(event.target.value)}
            autoComplete="off"
            autoCapitalize="characters"
            spellCheck={false}
            aria-invalid={tried && typedError ? true : undefined}
            aria-describedby={`${id}-typed-error`}
          />
          <FieldError id={`${id}-typed-error`} errors={tried && typedError ? [{ message: typedError }] : undefined} />
        </Field>
      )}

      {error && <Notice tone="danger">{error}</Notice>}

      <AlertDialogFooter>
        <AlertDialogCancel disabled={pending}>{dismissLabel ?? t.common.cancel}</AlertDialogCancel>
        <Button type="submit" variant={destructive ? "destructive" : "default"} disabled={pending}>
          {pending && <Spinner aria-hidden="true" />}
          {pending ? busyLabel : confirmLabel}
        </Button>
      </AlertDialogFooter>
    </form>
  );
}
