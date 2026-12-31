import type { Metadata } from "next";

import { PlatformAuditLogScreen } from "@/components/screens/platform/audit-log-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.platformAudit.pageTitle };

export default function PlatformAuditLogPage() {
  return <PlatformAuditLogScreen />;
}
