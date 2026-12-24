"use client";

import { useMemo, type ReactNode } from "react";
import Link from "next/link";
import { ShieldCheck } from "lucide-react";

import { RequireUser } from "@/components/auth/require-user";
import { AppShell } from "@/components/shell/app-shell";
import { UserMenu } from "@/components/shell/user-menu";
import { ErrorState } from "@/components/states/error-state";
import { Button } from "@/components/ui/button";
import { useSessionUser } from "@/lib/auth/session-context";
import { useT } from "@/lib/messages";
import { platformNav } from "@/lib/navigation";
import { routes } from "@/lib/routes";

/** The frame of the platform console, where institutions are looked after from the outside. */
export function PlatformShell({ children }: { children: ReactNode }) {
  return (
    <RequireUser>
      <Gate>{children}</Gate>
    </RequireUser>
  );
}

function Gate({ children }: { children: ReactNode }) {
  const t = useT();
  const user = useSessionUser();
  const nav = useMemo(() => platformNav(t), [t]);

  if (!user.platformAdministrator) {
    return (
      <ErrorState
        fullPage
        title={t.platform.notAllowedTitle}
        message={t.platform.notAllowedBody}
        action={
          <Button asChild>
            <Link href={routes.root}>{t.common.backHome}</Link>
          </Button>
        }
      />
    );
  }

  return (
    <AppShell
      nav={nav}
      mobileTitle={t.platform.title}
      sidebarHeader={
        <div className="flex items-center gap-3 px-1 py-1">
          <span
            aria-hidden="true"
            className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground"
          >
            <ShieldCheck className="size-[1.15rem]" />
          </span>
          <span className="min-w-0">
            <span className="block truncate text-sm leading-tight font-semibold">{t.app.name}</span>
            <span className="block truncate text-xs text-muted-foreground">{t.platform.title}</span>
          </span>
        </div>
      }
      actions={<UserMenu roles={["PLATFORM_ADMIN"]} />}
    >
      {children}
    </AppShell>
  );
}
