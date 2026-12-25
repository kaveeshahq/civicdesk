"use client";

import { useState, type FormEventHandler, type ReactNode } from "react";

import { Notice } from "@/components/notice";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Spinner } from "@/components/ui/spinner";
import { useT } from "@/lib/messages";
import { useReturnFocus } from "@/lib/use-return-focus";

/**
 * A form in a panel at the side, so the list behind it stays in view.
 *
 * It is careful with what people type: a click beside the panel does not close it, and
 * closing a form that has been changed asks first. While saving, it cannot be closed.
 */
export function FormSheet({
  open,
  onClose,
  title,
  description,
  dirty,
  busy,
  error,
  notice,
  submitLabel,
  busyLabel,
  onSubmit,
  children,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  /** Whether anything was typed that closing would lose. */
  dirty: boolean;
  busy: boolean;
  /** A problem with the form as a whole, shown above the buttons where it cannot be missed. */
  error?: string | null;
  /** Something else to say above the buttons, such as "someone else changed this". */
  notice?: ReactNode;
  submitLabel: string;
  busyLabel?: string;
  onSubmit: FormEventHandler<HTMLFormElement>;
  children: ReactNode;
}) {
  const t = useT();
  const [asking, setAsking] = useState(false);
  const panelFocus = useReturnFocus();
  const questionFocus = useReturnFocus();

  function requestClose() {
    if (busy) {
      return;
    }
    if (dirty) {
      setAsking(true);
    } else {
      onClose();
    }
  }

  return (
    <>
      <Sheet open={open} onOpenChange={(next) => !next && requestClose()}>
        <SheetContent
          className="gap-0 p-0 data-[side=right]:w-full data-[side=right]:sm:max-w-lg"
          onInteractOutside={(event) => event.preventDefault()}
          {...panelFocus}
        >
          <form onSubmit={onSubmit} noValidate className="flex h-full min-h-0 flex-col">
            <SheetHeader className="border-b p-4 pr-12 sm:px-6">
              <SheetTitle className="text-lg font-semibold text-balance">{title}</SheetTitle>
              {description && <SheetDescription className="leading-relaxed">{description}</SheetDescription>}
            </SheetHeader>
            <div className="min-h-0 flex-1 overflow-y-auto p-4 sm:px-6 sm:py-5">{children}</div>
            <div className="space-y-3 border-t bg-muted/40 p-4 sm:px-6">
              {notice}
              {error && <Notice tone="danger">{error}</Notice>}
              <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
                <Button type="button" variant="outline" onClick={requestClose} disabled={busy}>
                  {t.common.cancel}
                </Button>
                <Button type="submit" disabled={busy}>
                  {busy && <Spinner aria-hidden="true" />}
                  {busy ? (busyLabel ?? t.common.saving) : submitLabel}
                </Button>
              </div>
            </div>
          </form>
        </SheetContent>
      </Sheet>

      <AlertDialog open={asking} onOpenChange={setAsking}>
        <AlertDialogContent {...questionFocus}>
          <AlertDialogHeader>
            <AlertDialogTitle>{t.common.discardTitle}</AlertDialogTitle>
            <AlertDialogDescription>{t.common.discardBody}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t.common.keepEditing}</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              onClick={() => {
                setAsking(false);
                onClose();
              }}
            >
              {t.common.discard}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  );
}
