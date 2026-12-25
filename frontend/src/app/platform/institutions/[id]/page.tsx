import type { Metadata } from "next";

import { InstitutionDetailScreen } from "@/components/screens/platform/institution-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.platformInstitutions.pageTitle };

export default function PlatformInstitutionPage() {
  return <InstitutionDetailScreen />;
}
