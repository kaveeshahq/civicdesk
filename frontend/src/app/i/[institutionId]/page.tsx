import type { Metadata } from "next";

import { HomeScreen } from "@/components/screens/home-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.home.pageTitle };

export default function WorkspaceHomePage() {
  return <HomeScreen />;
}
