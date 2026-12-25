"use client";

import { useLayoutEffect, useRef } from "react";

/**
 * Next.js keeps a page alive in the background when you leave it, so that going back is
 * instant. A panel or dialog left open would still be open on coming back, and anything
 * secret it showed would still be held. This closes it on the way out.
 */
export function useCloseOnLeave(close: () => void): void {
  const latest = useRef(close);
  useLayoutEffect(() => {
    latest.current = close;
  });
  useLayoutEffect(() => () => latest.current(), []);
}
