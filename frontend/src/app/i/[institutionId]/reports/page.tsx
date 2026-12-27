import type { Metadata } from "next";

import { ReportsScreen } from "@/components/screens/reports-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.reports.pageTitle };

export default function ReportsPage() {
  return <ReportsScreen />;
}
