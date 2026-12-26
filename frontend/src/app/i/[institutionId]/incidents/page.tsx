import type { Metadata } from "next";

import { IncidentsScreen } from "@/components/screens/incidents-list-screen";
import { en } from "@/lib/messages/en";

// IT staff get the incidents here and everyone else the service status: the tab says what both are about.
export const metadata: Metadata = { title: en.serviceStatus.pageTitle };

export default function IncidentsPage() {
  return <IncidentsScreen />;
}
