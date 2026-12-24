import { MutationCache, QueryCache, QueryClient } from "@tanstack/react-query";

import { ApiError, isSignedOut } from "@/lib/api/client";
import { queryKeys } from "@/lib/query-keys";

/** Trying again helps when the network or the server stumbled, never when the answer was "no". */
export function shouldRetry(failureCount: number, error: unknown): boolean {
  if (failureCount >= 2) {
    return false;
  }
  if (error instanceof ApiError) {
    return error.status === 0 || error.status >= 500;
  }
  return false;
}

export function createQueryClient(): QueryClient {
  // Any answer of "nobody is signed in" means the session is over. Recording that in one
  // place lets the whole app react: the screen asks the person to sign in again.
  const noteSignedOut = (error: unknown) => {
    if (isSignedOut(error)) {
      client.setQueryData(queryKeys.me, null);
    }
  };
  const client: QueryClient = new QueryClient({
    queryCache: new QueryCache({ onError: noteSignedOut }),
    mutationCache: new MutationCache({ onError: noteSignedOut }),
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        retry: shouldRetry,
        refetchOnWindowFocus: true,
      },
      mutations: {
        retry: false,
      },
    },
  });
  return client;
}
