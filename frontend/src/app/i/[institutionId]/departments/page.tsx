import type { Metadata } from "next";

import { UnitsScreen } from "@/components/screens/units-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.structure.departments.pageTitle };

export default function DepartmentsPage() {
  return <UnitsScreen kind="departments" />;
}
