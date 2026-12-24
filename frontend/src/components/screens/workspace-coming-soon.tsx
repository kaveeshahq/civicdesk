"use client";

import { ComingSoonScreen } from "@/components/screens/coming-soon-screen";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { institutionNav } from "@/lib/navigation";
import { routes } from "@/lib/routes";

export function WorkspaceComingSoon() {
  const t = useT();
  const { institutionId, membership } = useWorkspace();
  return (
    <ComingSoonScreen
      nav={institutionNav(institutionId, membership.permissions, t)}
      home={routes.workspace(institutionId)}
    />
  );
}
