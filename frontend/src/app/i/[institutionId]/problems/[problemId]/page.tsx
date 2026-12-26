import type { Metadata } from "next";

import { ProblemDetailScreen } from "@/components/screens/problem-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.problems.pageTitle };

export default function ProblemPage() {
  return <ProblemDetailScreen />;
}
