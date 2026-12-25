import type { Metadata } from "next";

import { CasesListScreen } from "@/components/screens/cases-list-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.cases.pageTitle };

export default function CasesPage() {
  return <CasesListScreen />;
}
