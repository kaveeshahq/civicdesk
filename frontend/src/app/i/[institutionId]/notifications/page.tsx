import type { Metadata } from "next";

import { NotificationsScreen } from "@/components/screens/notifications-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.notifications.pageTitle };

export default function NotificationsPage() {
  return <NotificationsScreen />;
}
