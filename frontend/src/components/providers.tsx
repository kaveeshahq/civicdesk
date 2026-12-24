"use client";

import { useEffect, type ReactNode } from "react";
import { QueryClientProvider, type QueryClient } from "@tanstack/react-query";

import { ThemeProvider } from "@/components/theme/theme-provider";
import { Toaster } from "@/components/ui/sonner";
import { TooltipProvider } from "@/components/ui/tooltip";
import { watchActivity } from "@/lib/activity";
import { MessagesProvider } from "@/lib/messages";
import { createQueryClient } from "@/lib/query-client";

let browserQueryClient: QueryClient | undefined;

function getQueryClient(): QueryClient {
  // On the server every render gets its own, so nothing is shared between people.
  if (typeof window === "undefined") {
    return createQueryClient();
  }
  browserQueryClient ??= createQueryClient();
  return browserQueryClient;
}

/** Everything the screens rely on: fetched data, texts, the theme, tooltips and toasts. */
export function Providers({ children }: { children: ReactNode }) {
  useEffect(() => {
    watchActivity();
  }, []);

  return (
    <QueryClientProvider client={getQueryClient()}>
      <MessagesProvider>
        <ThemeProvider>
          <TooltipProvider delayDuration={300}>{children}</TooltipProvider>
          <Toaster position="top-center" closeButton />
        </ThemeProvider>
      </MessagesProvider>
    </QueryClientProvider>
  );
}
