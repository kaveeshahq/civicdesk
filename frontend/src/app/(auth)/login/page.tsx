import type { Metadata } from "next";

import { LoginScreen } from "@/components/screens/login-screen";
import { en } from "@/lib/messages/en";

export const metadata: Metadata = { title: en.login.pageTitle };

export default function LoginPage() {
  return <LoginScreen />;
}
