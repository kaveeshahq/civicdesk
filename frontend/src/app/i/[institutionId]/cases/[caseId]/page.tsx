import type { Metadata } from "next";

import { CaseDetailScreen } from "@/components/screens/case-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.cases.pageTitle };

export default function CasePage() {
  return <CaseDetailScreen />;
}
