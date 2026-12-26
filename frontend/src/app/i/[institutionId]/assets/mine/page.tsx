import type { Metadata } from "next";

import { MyEquipmentScreen } from "@/components/screens/my-equipment-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.assets.mine.pageTitle };

export default function MyEquipmentPage() {
  return <MyEquipmentScreen />;
}
