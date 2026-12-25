"use client";

import { useRef } from "react";

/**
 * What has the keyboard focus now, and what had it just before. A field that takes the
 * focus for itself as its dialog appears (`autoFocus`) does so before the dialog is asked
 * where the focus came from; by then only this memory still knows the answer.
 */
let focusedNow: HTMLElement | null = null;
let focusedBefore: HTMLElement | null = null;

if (typeof document !== "undefined") {
  document.addEventListener(
    "focusin",
    (event) => {
      focusedBefore = focusedNow;
      focusedNow = event.target instanceof HTMLElement ? event.target : null;
    },
    true,
  );
  document.addEventListener(
    "focusout",
    (event) => {
      // The focus went nowhere (a click on empty space, another window): nothing to remember.
      if (!event.relatedTarget) {
        focusedBefore = null;
        focusedNow = null;
      }
    },
    true,
  );
}

/**
 * Puts the keyboard focus back where it was when a panel or dialog closes.
 *
 * A dialog with a button of its own does this by itself. Ours are opened from elsewhere:
 * a row's "…" menu, a button in the page header, another form. Without this the focus
 * would drop to the top of the page, and somebody using the keyboard or a screen reader
 * would have to find their place again after every "Cancel".
 *
 * Spread the result onto the dialog's content element.
 */
export function useReturnFocus() {
  const opener = useRef<HTMLElement | null>(null);
  return {
    // The dialog has just been put on the page. What has the focus is what opened it, unless
    // a field inside was quicker to take it: then it is what had the focus before that.
    ref: (dialog: HTMLElement | null) => {
      if (!dialog) {
        return;
      }
      const active = document.activeElement instanceof HTMLElement ? document.activeElement : null;
      if (!dialog.contains(active)) {
        opener.current = active;
      } else {
        opener.current = focusedBefore && !dialog.contains(focusedBefore) ? focusedBefore : null;
      }
    },
    // Runs just before the dialog itself takes the focus, which is later still: a menu that
    // led here has closed by now and handed the focus back to its button.
    onOpenAutoFocus: () => {
      opener.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    },
    onCloseAutoFocus: (event: Event) => {
      event.preventDefault();
      const target = opener.current;
      opener.current = null;
      if (target?.isConnected) {
        target.focus();
        return;
      }
      // What opened it is gone (a row that was removed, a form that closed): the page itself.
      const page = [...document.querySelectorAll<HTMLElement>("main")].find((main) => main.offsetParent !== null);
      page?.focus();
    },
  };
}
