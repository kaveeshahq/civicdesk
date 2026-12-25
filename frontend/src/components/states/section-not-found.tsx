"use client";

import Link from "next/link";
import { SearchX } from "lucide-react";

import { EmptyState } from "@/components/states/empty-state";
import { Button } from "@/components/ui/button";
import { useT } from "@/lib/messages";

/**
 * Shown for an address that leads nowhere for this person: one that does not exist, or one
 * that belongs to a role they do not have. Both look the same, so the app does not hint at
 * what else there is.
 */
export function SectionNotFound({ home }: { home: string }) {
  const t = useT();
  return (
    <EmptyState
      icon={SearchX}
      title={t.errors.notFoundTitle}
      action={
        <Button asChild variant="outline">
          <Link href={home}>{t.common.backHome}</Link>
        </Button>
      }
      className="py-20"
    >
      {t.errors.notFoundBody}
    </EmptyState>
  );
}
