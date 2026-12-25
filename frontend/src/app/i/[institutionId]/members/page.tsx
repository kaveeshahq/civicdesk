import type { Metadata } from "next";

import { MembersScreen } from "@/components/screens/members-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.members.pageTitle };

export default function MembersPage() {
  return <MembersScreen />;
}
