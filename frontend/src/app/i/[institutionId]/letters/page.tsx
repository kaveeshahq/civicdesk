import type { Metadata } from "next";

import { LettersListScreen } from "@/components/screens/letters-list-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.letters.pageTitle };

export default function LettersPage() {
  return <LettersListScreen />;
}
