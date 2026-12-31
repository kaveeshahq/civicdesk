"use client";

import { SectionNotFound } from "@/components/states/section-not-found";
import { useWorkspace } from "@/lib/institutions/workspace";
import { routes } from "@/lib/routes";

/** An address inside an institution that leads to no screen: says so, and offers the way home. */
export function WorkspaceNotFound() {
  const { institutionId } = useWorkspace();
  return <SectionNotFound home={routes.workspace(institutionId)} />;
}
