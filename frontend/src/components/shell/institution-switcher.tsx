"use client";

import Link from "next/link";
import { Building2, Check, ChevronsUpDown, LayoutGrid } from "lucide-react";

import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import type { MyInstitution } from "@/lib/api/types";
import { useT } from "@/lib/messages";
import { routes } from "@/lib/routes";

function Current({ name, code }: { name: string; code?: string }) {
  return (
    <>
      <span
        aria-hidden="true"
        className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground"
      >
        <Building2 className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 text-left" title={name}>
        <span className="block truncate text-sm leading-tight font-semibold">{name}</span>
        {code && <span className="block truncate text-xs text-muted-foreground">{code}</span>}
      </span>
    </>
  );
}

/**
 * Says which institution this is. For someone who belongs to several, it is also the way
 * to move to another one.
 */
export function InstitutionSwitcher({
  current,
  institutions,
}: {
  current: MyInstitution | null;
  institutions: readonly MyInstitution[];
}) {
  const t = useT();
  const name = current?.name ?? t.app.name;
  const others = institutions.filter((institution) => institution.status === "ACTIVE");

  if (institutions.length <= 1) {
    return (
      <div className="flex items-center gap-3 px-1 py-1" data-testid="current-institution">
        <Current name={name} code={current?.code} />
      </div>
    );
  }

  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        data-testid="current-institution"
        aria-label={`${t.institutions.current}: ${name}. ${t.institutions.switch}`}
        className="flex w-full items-center gap-3 rounded-lg px-1 py-1 outline-none hover:bg-muted focus-visible:ring-3 focus-visible:ring-ring/50"
      >
        <Current name={name} code={current?.code} />
        <ChevronsUpDown aria-hidden="true" className="size-4 shrink-0 text-muted-foreground" />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="start" className="w-(--radix-dropdown-menu-trigger-width) min-w-60">
        <DropdownMenuLabel>{t.institutions.switch}</DropdownMenuLabel>
        {others.map((institution) => (
          <DropdownMenuItem key={institution.id} asChild>
            <Link href={routes.workspace(institution.id)}>
              <span className="min-w-0 flex-1 truncate">{institution.name}</span>
              {institution.id === current?.id && <Check aria-hidden="true" className="size-4" />}
            </Link>
          </DropdownMenuItem>
        ))}
        <DropdownMenuSeparator />
        <DropdownMenuItem asChild>
          <Link href={routes.institutions}>
            <LayoutGrid aria-hidden="true" />
            {t.institutions.all}
          </Link>
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
