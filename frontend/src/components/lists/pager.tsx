"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";

import { Button } from "@/components/ui/button";
import { shownRange } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/** Under a list: how much of it is on screen, and the way to the rest. */
export function Pager({
  page,
  shown,
  onPage,
}: {
  page: { number: number; size: number; totalElements: number; totalPages: number };
  /** How many rows are on screen right now. */
  shown: number;
  /** Asked for with the page number people see, starting at 1. */
  onPage: (page: number) => void;
}) {
  const t = useT();
  const range = shownRange(page, shown);
  if (!range) {
    return null;
  }
  const current = page.number + 1;
  return (
    <nav aria-label={t.common.pages} className="mt-4 flex flex-wrap items-center justify-between gap-3">
      <p className="text-sm text-muted-foreground" aria-live="polite">
        {fill(t.common.showing, range)}
      </p>
      {page.totalPages > 1 && (
        <div className="flex gap-2">
          <Button variant="outline" disabled={current <= 1} onClick={() => onPage(current - 1)}>
            <ChevronLeft aria-hidden="true" />
            {t.common.previous}
          </Button>
          <Button variant="outline" disabled={current >= page.totalPages} onClick={() => onPage(current + 1)}>
            {t.common.next}
            <ChevronRight aria-hidden="true" />
          </Button>
        </div>
      )}
    </nav>
  );
}
