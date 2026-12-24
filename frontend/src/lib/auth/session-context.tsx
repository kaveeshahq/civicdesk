"use client";

import { createContext, useContext } from "react";

import type { CurrentUser } from "@/lib/api/types";

export const SessionContext = createContext<CurrentUser | null>(null);

/** The signed-in person. Only for screens behind `RequireUser`, where there always is one. */
export function useSessionUser(): CurrentUser {
  const user = useContext(SessionContext);
  if (!user) {
    throw new Error("useSessionUser needs RequireUser above it");
  }
  return user;
}
