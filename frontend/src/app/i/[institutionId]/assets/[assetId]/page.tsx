import type { Metadata } from "next";

import { AssetDetailScreen } from "@/components/screens/asset-detail-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.assets.pageTitle };

export default function AssetPage() {
  return <AssetDetailScreen />;
}
