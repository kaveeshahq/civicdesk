import type { Metadata } from "next";

import { ProcurementListScreen } from "@/components/screens/procurement-list-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.procurement.pageTitle };

export default function ProcurementPage() {
  return <ProcurementListScreen />;
}
