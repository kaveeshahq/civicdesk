"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, isSignedOut } from "@/lib/api/client";
import type { CurrentUser } from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";
import { loginPath } from "@/lib/routes";

/** Who is signed in, or null when nobody is. */
async function fetchCurrentUser(): Promise<CurrentUser | null> {
  try {
    return await api.get<CurrentUser>("/auth/me");
  } catch (error) {
    if (isSignedOut(error)) {
      return null;
    }
    throw error;
  }
}

export function useCurrentUser() {
  return useQuery({
    queryKey: queryKeys.me,
    queryFn: fetchCurrentUser,
    staleTime: 5 * 60_000,
  });
}

export interface Credentials {
  email: string;
  password: string;
}

export function useSignIn() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (credentials: Credentials) => api.post<CurrentUser>("/auth/login", credentials),
    onSuccess: (user) => {
      queryClient.setQueryData(queryKeys.me, user);
    },
  });
}

/**
 * Signs out and loads the sign-in page from scratch. The full reload is on purpose: it
 * throws away everything the app held in memory, so nothing of this person's work can be
 * seen by whoever uses the computer next.
 */
export function useSignOut() {
  return useMutation({
    mutationFn: async (options: { next?: string } | void) => {
      try {
        await api.post<void>("/auth/logout");
      } catch (error) {
        // Already signed out is as good as signed out.
        if (!isSignedOut(error)) {
          throw error;
        }
      }
      return options ?? {};
    },
    onSuccess: ({ next }) => {
      window.location.assign(loginPath({ next, reason: next ? undefined : "signed-out" }));
    },
  });
}
