import type { Metadata } from "next";

import { InstitutionsScreen } from "@/components/screens/institutions-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.institutions.pageTitle };

export default function InstitutionsPage() {
  return <InstitutionsScreen />;
}
