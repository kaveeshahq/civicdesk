"use client";

import { useCallback } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";

import { withListParams } from "@/lib/list-params";

/** Reads a list's filters from the address bar, and changes them there. */
export function useListParams() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const set = useCallback(
    (changes: Record<string, string | number | null | undefined>, options: { replace?: boolean } = {}) => {
      // Read the address as it is now, not as it was when this was last drawn, so two
      // quick changes do not undo each other.
      const href = withListParams(pathname, window.location.search, changes);
      if (options.replace) {
        router.replace(href, { scroll: false });
      } else {
        router.push(href, { scroll: false });
      }
    },
    [pathname, router],
  );

  return { params: searchParams, set };
}
