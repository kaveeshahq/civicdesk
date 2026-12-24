"use client";

import Link from "next/link";
import { SearchX } from "lucide-react";

import { EmptyState } from "@/components/states/empty-state";
import { Button } from "@/components/ui/button";
import { useT } from "@/lib/messages";
import { routes } from "@/lib/routes";

export function NotFoundScreen() {
  const t = useT();
  return (
    <main className="flex min-h-svh items-center justify-center">
      <EmptyState
        icon={SearchX}
        title={t.errors.notFoundTitle}
        action={
          <Button asChild>
            <Link href={routes.root}>{t.common.backHome}</Link>
          </Button>
        }
      >
        {t.errors.notFoundBody}
      </EmptyState>
    </main>
  );
}
