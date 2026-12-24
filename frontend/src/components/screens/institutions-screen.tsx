"use client";

import { useEffect, useId, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Building2, ChevronRight, MailOpen, SearchX } from "lucide-react";
import { cn } from "cn";

import { RequireUser } from "@/components/auth/require-user";
import { SimpleHeader } from "@/components/shell/simple-header";
import { EmptyState } from "@/components/states/empty-state";
import { ErrorState } from "@/components/states/error-state";
import { institutionStatusTone, StatusBadge } from "@/components/status-badge";
import { Field, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import type { MyInstitution } from "@/lib/api/types";
import { useSessionUser } from "@/lib/auth/session-context";
import { useMyInstitutions } from "@/lib/institutions/queries";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";

/** Shown to someone who belongs to several institutions: pick the one to work in. */
export function InstitutionsScreen() {
  return (
    <RequireUser>
      <div className="flex min-h-svh flex-col">
        <SimpleHeader />
        <main className="flex-1 px-4 py-10 sm:px-6">
          <div className="mx-auto w-full max-w-2xl">
            <Picker />
          </div>
        </main>
      </div>
    </RequireUser>
  );
}

/** Finds by name or code, ignoring capitals. */
export function matchesInstitution(institution: Pick<MyInstitution, "name" | "code">, search: string): boolean {
  const wanted = search.trim().toLowerCase();
  return !wanted || institution.name.toLowerCase().includes(wanted) || institution.code.toLowerCase().includes(wanted);
}

function Picker() {
  const t = useT();
  const router = useRouter();
  const user = useSessionUser();
  const institutions = useMyInstitutions(!user.platformAdministrator);
  const [search, setSearch] = useState("");
  const searchId = useId();

  // A Platform Administrator belongs to no institution. Their place is the console.
  useEffect(() => {
    if (user.platformAdministrator) {
      router.replace(routes.platform);
    }
  }, [user.platformAdministrator, router]);

  if (user.platformAdministrator || institutions.isPending) {
    return (
      <div className="space-y-3" role="status" aria-label={t.app.loading}>
        <Skeleton className="h-8 w-2/3" />
        <Skeleton className="h-4 w-full" />
        <Skeleton className="mt-6 h-20 w-full rounded-xl" />
        <Skeleton className="h-20 w-full rounded-xl" />
      </div>
    );
  }
  if (institutions.isError && !institutions.data) {
    return (
      <ErrorState
        error={institutions.error}
        onRetry={() => void institutions.refetch()}
        retrying={institutions.isFetching}
      />
    );
  }

  const all = institutions.data ?? [];
  if (all.length === 0) {
    return (
      <EmptyState icon={MailOpen} title={t.institutions.noneTitle} className="py-16">
        {t.institutions.noneBody}
      </EmptyState>
    );
  }

  const anyOpen = all.some((institution) => institution.status === "ACTIVE");
  const shown = all.filter((institution) => matchesInstitution(institution, search));
  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <h1 className="text-2xl font-semibold tracking-tight text-balance">{anyOpen ? t.institutions.title : t.institutions.titleNoneOpen}</h1>
        {all.length > 1 && <p className="text-sm leading-relaxed text-muted-foreground">{t.institutions.subtitle}</p>}
      </div>

      {all.length > 5 && (
        <Field>
          <FieldLabel htmlFor={searchId}>{t.institutions.search}</FieldLabel>
          <Input
            id={searchId}
            type="search"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder={t.institutions.searchPlaceholder}
          />
        </Field>
      )}

      {shown.length === 0 ? (
        <EmptyState icon={SearchX} title={t.institutions.noMatchTitle}>
          {t.institutions.noMatchBody}
        </EmptyState>
      ) : (
        <ul className="space-y-3">
          {shown.map((institution) => (
            <li key={institution.id}>
              <InstitutionCard institution={institution} />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function InstitutionCard({ institution }: { institution: MyInstitution }) {
  const t = useT();
  const open = institution.status === "ACTIVE";
  const body = (
    <>
      <span
        aria-hidden="true"
        className={cn(
          "flex size-11 shrink-0 items-center justify-center rounded-lg",
          open ? "bg-primary/10 text-primary" : "bg-muted text-muted-foreground",
        )}
      >
        <Building2 className="size-5" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className="block truncate font-semibold">{institution.name}</span>
        <span className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
          <span>{institution.code}</span>
          {!open && (
            <StatusBadge tone={institutionStatusTone(institution.status)}>
              {t.institutionStatus[institution.status] ?? institution.status}
            </StatusBadge>
          )}
        </span>
        {!open && (
          <span className="block text-sm leading-relaxed text-muted-foreground">
            {fill(t.workspace.notActive[institution.status] ?? t.institutions.notOpen, { name: institution.name })}
          </span>
        )}
      </span>
      {open && <ChevronRight aria-hidden="true" className="size-5 shrink-0 self-center text-muted-foreground" />}
    </>
  );

  if (!open) {
    return <div className="flex gap-4 rounded-xl border border-dashed bg-muted/30 p-4">{body}</div>;
  }
  return (
    <Link
      href={routes.workspace(institution.id)}
      className="flex gap-4 rounded-xl border bg-card p-4 transition-colors outline-none hover:border-primary/40 hover:bg-accent/40 focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      {body}
    </Link>
  );
}
