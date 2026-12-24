"use client";

import { useEffect, useState, type ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";

import { SessionLock } from "@/components/auth/session-lock";
import { Splash } from "@/components/splash";
import { ErrorState } from "@/components/states/error-state";
import { sessionSurelyOver } from "@/lib/activity";
import { lastBackendRequestAt } from "@/lib/api/client";
import type { CurrentUser } from "@/lib/api/types";
import { useCurrentUser } from "@/lib/auth/session";
import { SessionContext } from "@/lib/auth/session-context";
import { queryKeys } from "@/lib/query-keys";
import { loginPath } from "@/lib/routes";

/**
 * Lets only signed-in people through.
 *
 *  - Nobody signed in: off to the sign-in page, which brings them back here afterwards.
 *  - The session ended while they were here: the page stays, covered by a "sign in again"
 *    box, so that nothing they typed is lost.
 *
 * This only decides what is shown. The backend checks every single request by itself.
 */
export function RequireUser({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const queryClient = useQueryClient();
  const { data: user, isPending, error, refetch, isFetching } = useCurrentUser();

  // Remember who was here, to tell "never signed in" from "signed out a moment ago".
  const [lastKnown, setLastKnown] = useState<CurrentUser | null>(null);
  if (user && user !== lastKnown) {
    setLastKnown(user);
  }

  const mustSignIn = !isPending && !error && !user && !lastKnown;
  useEffect(() => {
    if (mustSignIn) {
      router.replace(loginPath({ next: pathname }));
    }
  }, [mustSignIn, pathname, router]);

  // Once the backend has certainly ended the session, find out and cover the screen, also
  // when nobody is at the computer. Asking any earlier would keep the session alive.
  const signedIn = Boolean(user);
  useEffect(() => {
    if (!signedIn) {
      return;
    }
    const timer = window.setInterval(() => {
      if (sessionSurelyOver(lastBackendRequestAt(), Date.now())) {
        void queryClient.invalidateQueries({ queryKey: queryKeys.me, exact: true });
      }
    }, 20_000);
    return () => window.clearInterval(timer);
  }, [signedIn, queryClient]);

  if (isPending) {
    return <Splash />;
  }
  const shown = user ?? lastKnown;
  if (!shown) {
    if (error) {
      return <ErrorState fullPage error={error} onRetry={() => void refetch()} retrying={isFetching} />;
    }
    return <Splash />;
  }
  return (
    <SessionContext.Provider value={shown}>
      {children}
      {!user && <SessionLock user={shown} />}
    </SessionContext.Provider>
  );
}
