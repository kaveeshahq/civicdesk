import type { Metadata } from "next";

import { LetterDetailScreen } from "@/components/screens/letter-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.letters.pageTitle };

export default function LetterPage() {
  return <LetterDetailScreen />;
}
