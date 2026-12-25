import type { Metadata } from "next";

import { UnitsScreen } from "@/components/screens/units-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.structure.locations.pageTitle };

export default function LocationsPage() {
  return <UnitsScreen kind="locations" />;
}
