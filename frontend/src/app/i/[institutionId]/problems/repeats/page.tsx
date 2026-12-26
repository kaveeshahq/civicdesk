import type { Metadata } from "next";

import { ProblemRepeatsScreen } from "@/components/screens/problem-repeats-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.problems.repeats.pageTitle };

export default function ProblemRepeatsPage() {
  return <ProblemRepeatsScreen />;
}
