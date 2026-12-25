"use client";

import { useCallback, useState } from "react";

import { useCloseOnLeave } from "@/lib/use-close-on-leave";

interface PanelState<T> {
  /** Goes up by one at every opening. Used as the panel's `key`, so each opening starts fresh. */
  seq: number;
  open: boolean;
  /** What the panel is about. Kept while it slides shut, so it does not empty on the way out. */
  target: T | null;
}

/**
 * Keeps track of a side panel or dialog that is opened for one thing at a time: a new
 * record, or one particular row. It closes itself when the page is left.
 */
export function usePanel<T>() {
  const [state, setState] = useState<PanelState<T>>({ seq: 0, open: false, target: null });
  const show = useCallback((target: T) => setState((s) => ({ seq: s.seq + 1, open: true, target })), []);
  const hide = useCallback(() => setState((s) => (s.open ? { ...s, open: false } : s)), []);
  useCloseOnLeave(hide);
  return { ...state, show, hide };
}
