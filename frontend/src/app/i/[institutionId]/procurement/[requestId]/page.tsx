import type { Metadata } from "next";

import { ProcurementDetailScreen } from "@/components/screens/procurement-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.procurement.pageTitle };

export default function ProcurementRequestPage() {
  return <ProcurementDetailScreen />;
}
