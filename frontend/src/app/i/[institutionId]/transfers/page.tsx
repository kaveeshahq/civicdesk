import type { Metadata } from "next";

import { TransfersListScreen } from "@/components/screens/transfers-list-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.transfers.pageTitle };

export default function TransfersPage() {
  return <TransfersListScreen />;
}
