"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { Splash } from "@/components/splash";
import { ErrorState } from "@/components/states/error-state";
import { useCurrentUser } from "@/lib/auth/session";
import { institutionToOpen, lastInstitution } from "@/lib/institutions/last-used";
import { useMyInstitutions } from "@/lib/institutions/queries";
import { loginPath, routes } from "@/lib/routes";

/**
 * The front door. It shows nothing of its own: it works out where this person belongs and
 * sends them there.
 *
 *  - nobody signed in: the sign-in page;
 *  - a Platform Administrator: the platform console;
 *  - a member of one institution, or back in the one used last time: straight in;
 *  - otherwise: the list of their institutions, to choose from.
 */
export function Landing() {
  const router = useRouter();
  const me = useCurrentUser();
  const user = me.data;
  const isMember = Boolean(user) && !user?.platformAdministrator;
  const institutions = useMyInstitutions(isMember);

  useEffect(() => {
    if (me.isPending || me.isError) {
      return;
    }
    if (!user) {
      router.replace(loginPath());
    } else if (user.platformAdministrator) {
      router.replace(routes.platform);
    } else if (institutions.data) {
      const institutionId = institutionToOpen(institutions.data, lastInstitution());
      router.replace(institutionId ? routes.workspace(institutionId) : routes.institutions);
    }
  }, [me.isPending, me.isError, user, institutions.data, router]);

  const failed = me.isError ? me : institutions.isError && !institutions.data ? institutions : null;
  if (failed) {
    return <ErrorState fullPage error={failed.error} onRetry={() => void failed.refetch()} retrying={failed.isFetching} />;
  }
  return <Splash />;
}
