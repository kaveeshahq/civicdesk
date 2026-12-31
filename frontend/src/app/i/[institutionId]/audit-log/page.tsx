import type { Metadata } from "next";

import { AuditLogScreen } from "@/components/screens/audit-log-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.audit.pageTitle };

export default function AuditLogPage() {
  return <AuditLogScreen />;
}
