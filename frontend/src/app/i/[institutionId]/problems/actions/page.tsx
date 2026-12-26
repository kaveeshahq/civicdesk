import type { Metadata } from "next";

import { ProblemActionsScreen } from "@/components/screens/problem-actions-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.problems.openActions.pageTitle };

export default function ProblemActionsPage() {
  return <ProblemActionsScreen />;
}
