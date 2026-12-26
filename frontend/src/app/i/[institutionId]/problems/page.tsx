import type { Metadata } from "next";

import { ProblemsListScreen } from "@/components/screens/problems-list-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.problems.pageTitle };

export default function ProblemsPage() {
  return <ProblemsListScreen />;
}
