"use client";

import { createContext, useContext } from "react";

import type { InstitutionRole, Membership, MyInstitution } from "@/lib/api/types";

export interface Workspace {
  institutionId: string;
  /** Name and code; absent only for the moment before the list of institutions has loaded. */
  institution: MyInstitution | null;
  membership: Membership;
  roles: readonly InstitutionRole[];
  /** Whether the person holds this permission here. For showing and hiding only. */
  can: (permission: string) => boolean;
}

export const WorkspaceContext = createContext<Workspace | null>(null);

/** The institution being worked in, and what the person may do there. */
export function useWorkspace(): Workspace {
  const workspace = useContext(WorkspaceContext);
  if (!workspace) {
    throw new Error("useWorkspace needs the workspace layout above it");
  }
  return workspace;
}
