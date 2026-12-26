import type { Metadata } from "next";

import { AssetsListScreen } from "@/components/screens/assets-list-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.assets.pageTitle };

export default function AssetsPage() {
  return <AssetsListScreen />;
}
