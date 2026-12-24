"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { Hammer, SearchX } from "lucide-react";

import { EmptyState } from "@/components/states/empty-state";
import { Button } from "@/components/ui/button";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import type { NavGroup } from "@/lib/navigation";

/**
 * Stands in for a section whose screens are not built yet, so the menu never leads to a
 * dead end. An address that belongs to no section gets the "not found" message instead.
 * Each part of Phase 9 replaces some of these with the real screens.
 */
export function ComingSoonScreen({ nav, home }: { nav: NavGroup[]; home: string }) {
  const t = useT();
  const { section } = useParams<{ section: string[] }>();
  const key = section?.[0];
  const known = nav.flatMap((group) => group.items).find((item) => item.key === key && item.key !== "home");

  const back = (
    <Button asChild variant="outline">
      <Link href={home}>{t.common.backHome}</Link>
    </Button>
  );

  if (!known) {
    return (
      <EmptyState icon={SearchX} title={t.errors.notFoundTitle} action={back} className="py-20">
        {t.errors.notFoundBody}
      </EmptyState>
    );
  }
  return (
    <EmptyState
      icon={Hammer}
      title={fill(t.comingSoon.title, { section: known.label })}
      action={back}
      className="py-20"
    >
      {t.comingSoon.body}
    </EmptyState>
  );
}
