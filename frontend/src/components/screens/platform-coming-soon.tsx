"use client";

import { ComingSoonScreen } from "@/components/screens/coming-soon-screen";
import { useT } from "@/lib/messages";
import { platformNav } from "@/lib/navigation";
import { routes } from "@/lib/routes";

export function PlatformComingSoon() {
  const t = useT();
  return <ComingSoonScreen nav={platformNav(t)} home={routes.platform} />;
}
