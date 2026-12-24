"use client";

import { LogOut } from "lucide-react";

import { ThemeChoices } from "@/components/theme/theme-toggle";
import { Avatar, AvatarFallback } from "@/components/ui/avatar";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { useSignOut } from "@/lib/auth/session";
import { useSessionUser } from "@/lib/auth/session-context";
import { initials } from "@/lib/format";
import { useT } from "@/lib/messages";

/** The round button with the person's initials: who they are here, how it looks, and the way out. */
export function UserMenu({ roles = [] }: { roles?: readonly string[] }) {
  const t = useT();
  const user = useSessionUser();
  const signOut = useSignOut();
  const roleNames = roles.map((role) => t.roles[role] ?? role);

  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        className="rounded-full outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
      >
        <Avatar className="size-9">
          <AvatarFallback className="bg-primary/10 text-sm font-medium text-primary">
            {initials(user.displayName)}
          </AvatarFallback>
        </Avatar>
        <span className="sr-only">
          {t.userMenu.open}: {user.displayName}
        </span>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-72">
        <div className="px-2 py-2">
          <p className="truncate text-sm font-medium">{user.displayName}</p>
          <p className="truncate text-xs text-muted-foreground">{user.email}</p>
          {roleNames.length > 0 && (
            <p className="mt-2 text-xs text-muted-foreground">
              <span className="sr-only">{t.userMenu.roles}: </span>
              {roleNames.join(" · ")}
            </p>
          )}
        </div>
        <DropdownMenuSeparator />
        <DropdownMenuLabel>{t.theme.label}</DropdownMenuLabel>
        <ThemeChoices />
        <DropdownMenuSeparator />
        <DropdownMenuItem
          disabled={signOut.isPending}
          onSelect={(event) => {
            event.preventDefault();
            signOut.mutate();
          }}
        >
          <LogOut aria-hidden="true" />
          {signOut.isPending ? t.userMenu.signingOut : t.userMenu.signOut}
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
