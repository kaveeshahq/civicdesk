import type { Metadata } from "next";

import { InvitationScreen } from "@/components/screens/invitation-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = {
  title: en.invitation.pageTitle,
  // The link is personal. It must not be remembered by search engines or passed on.
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};

export default function InvitationPage() {
  return <InvitationScreen />;
}
