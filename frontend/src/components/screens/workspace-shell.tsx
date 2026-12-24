"use client";

import { useEffect, useMemo, type ReactNode } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";

import { RequireUser } from "@/components/auth/require-user";
import { NotificationBell } from "@/components/notifications/notification-bell";
import { AppShell } from "@/components/shell/app-shell";
import { InstitutionSwitcher } from "@/components/shell/institution-switcher";
import { UserMenu } from "@/components/shell/user-menu";
import { Splash } from "@/components/splash";
import { ErrorState } from "@/components/states/error-state";
import { Button } from "@/components/ui/button";
import { ApiError, isApiError } from "@/lib/api/client";
import { useSessionUser } from "@/lib/auth/session-context";
import { rememberInstitution } from "@/lib/institutions/last-used";
import { useMembership, useMyInstitutions } from "@/lib/institutions/queries";
import { WorkspaceContext, type Workspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { institutionNav } from "@/lib/navigation";
import { routes } from "@/lib/routes";

/** The frame of everything inside one institution. */
export function WorkspaceShell({ children }: { children: ReactNode }) {
  const { institutionId } = useParams<{ institutionId: string }>();
  return (
    <RequireUser>
      <Gate institutionId={institutionId}>{children}</Gate>
    </RequireUser>
  );
}

/** The backend said this person may not be in this institution (any more). */
function refusesEntry(error: unknown): error is ApiError {
  return error instanceof ApiError && [403, 404, 409].includes(error.status);
}

function Gate({ institutionId, children }: { institutionId: string; children: ReactNode }) {
  const t = useT();
  const user = useSessionUser();
  const isMember = !user.platformAdministrator;
  const membership = useMembership(institutionId, isMember);
  const institutions = useMyInstitutions(isMember);
  const institution = institutions.data?.find((candidate) => candidate.id === institutionId) ?? null;

  const entered = Boolean(membership.data) && !refusesEntry(membership.error);
  useEffect(() => {
    if (entered) {
      rememberInstitution(institutionId);
    }
  }, [entered, institutionId]);

  const workspace = useMemo<Workspace | null>(() => {
    if (!membership.data) {
      return null;
    }
    const permissions = new Set(membership.data.permissions);
    return {
      institutionId,
      institution,
      membership: membership.data,
      roles: membership.data.roles,
      can: (permission) => permissions.has(permission),
    };
  }, [institutionId, institution, membership.data]);

  const nav = useMemo(
    () => (workspace ? institutionNav(institutionId, workspace.membership.permissions, t) : []),
    [institutionId, workspace, t],
  );

  if (!isMember) {
    return (
      <ErrorState
        fullPage
        title={t.workspace.platformAdminTitle}
        error={new ApiError({ status: 403, code: "institution.platform-administrator-not-allowed" })}
        action={
          <Button asChild>
            <Link href={routes.platform}>{t.workspace.goToPlatform}</Link>
          </Button>
        }
      />
    );
  }

  // A refusal counts even when older data is still at hand: being removed takes effect at once.
  if (refusesEntry(membership.error) || (membership.isError && !workspace)) {
    const error = membership.error;
    const refused = refusesEntry(error);
    const status = institution && institution.status !== "ACTIVE" ? institution.status : null;
    // Say why, where the list of institutions tells us: being set up, suspended or closed.
    const reason =
      isApiError(error, "institution.not-active") && status && t.workspace.notActive[status]
        ? fill(t.workspace.notActive[status], { name: institution?.name ?? "" })
        : undefined;
    return (
      <ErrorState
        fullPage
        title={refused ? t.workspace.unavailableTitle : undefined}
        error={error}
        message={reason}
        onRetry={refused ? undefined : () => void membership.refetch()}
        retrying={membership.isFetching}
        action={
          <Button asChild variant={refused ? "default" : "outline"}>
            <Link href={routes.institutions}>{t.workspace.choose}</Link>
          </Button>
        }
      />
    );
  }

  if (!workspace) {
    return <Splash />;
  }

  return (
    <WorkspaceContext.Provider value={workspace}>
      <AppShell
        nav={nav}
        mobileTitle={institution?.name ?? t.app.name}
        sidebarHeader={<InstitutionSwitcher current={institution} institutions={institutions.data ?? []} />}
        actions={
          <>
            <NotificationBell institutionId={institutionId} />
            <UserMenu roles={workspace.roles} />
          </>
        }
      >
        {children}
      </AppShell>
    </WorkspaceContext.Provider>
  );
}
