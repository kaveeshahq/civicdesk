import type { Metadata } from "next";

import { TransferDetailScreen } from "@/components/screens/transfer-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.transfers.pageTitle };

export default function TransferPage() {
  return <TransferDetailScreen />;
}
