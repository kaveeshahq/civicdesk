import type { Metadata } from "next";

import { InstitutionsListScreen } from "@/components/screens/platform/institutions-list-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.platformInstitutions.pageTitle };

export default function PlatformInstitutionsPage() {
  return <InstitutionsListScreen />;
}
