import type { Metadata } from "next";

import { IncidentDetailScreen } from "@/components/screens/incident-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.incidents.pageTitle };

export default function IncidentPage() {
  return <IncidentDetailScreen />;
}
