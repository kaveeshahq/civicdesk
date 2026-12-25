"use client";

import { useRef } from "react";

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
    // Runs just before the dialog takes the focus: what has it now is what opened it.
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
