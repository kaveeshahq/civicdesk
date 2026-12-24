import type { Metadata } from "next";

import { PlatformShell } from "@/components/screens/platform-shell";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.platform.pageTitle };

export default function PlatformLayout({ children }: LayoutProps<"/platform">) {
  return <PlatformShell>{children}</PlatformShell>;
}
