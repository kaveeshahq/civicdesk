import type { Metadata } from "next";

import { NotFoundScreen } from "@/components/screens/not-found-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.errors.notFoundTitle };

export default function NotFound() {
  return <NotFoundScreen />;
}
