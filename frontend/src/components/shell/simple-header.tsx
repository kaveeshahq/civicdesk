"use client";

import Link from "next/link";

import { Brand } from "@/components/brand";
import { UserMenu } from "@/components/shell/user-menu";
import { routes } from "@/lib/routes";

/** The top bar of signed-in pages that have no menu of their own. */
export function SimpleHeader() {
  return (
    <header className="flex h-14 items-center justify-between border-b bg-background px-4 sm:px-6">
      <Link href={routes.root} className="rounded-lg outline-none focus-visible:ring-3 focus-visible:ring-ring/50">
        <Brand />
      </Link>
      <UserMenu />
    </header>
  );
}
