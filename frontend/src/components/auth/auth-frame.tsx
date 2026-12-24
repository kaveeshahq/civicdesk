"use client";

import type { ReactNode } from "react";
import { Check } from "lucide-react";

import { Brand } from "@/components/brand";
import { ThemeToggle } from "@/components/theme/theme-toggle";
import { useT } from "@/lib/messages";

/** The frame around the pages people see before they are signed in. */
export function AuthFrame({ children }: { children: ReactNode }) {
  const t = useT();
  return (
    <div className="grid min-h-svh lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      <aside className="relative hidden flex-col justify-between overflow-hidden bg-[oklch(0.3_0.13_265)] p-10 text-white lg:flex">
        <div aria-hidden="true" className="pointer-events-none absolute -top-24 -right-24 size-96 rounded-full bg-white/5" />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute -bottom-32 -left-20 size-[28rem] rounded-full bg-white/5"
        />
        <Brand className="relative text-white [&>span:first-child]:bg-white [&>span:first-child]:text-[oklch(0.3_0.13_265)]" />
        <div className="relative max-w-md space-y-6">
          <p className="text-3xl leading-tight font-semibold text-balance">{t.app.tagline}</p>
          <ul className="space-y-3 text-[0.95rem] leading-relaxed text-white/85">
            {t.app.points.map((point) => (
              <li key={point} className="flex gap-3">
                <Check aria-hidden="true" className="mt-1 size-4 shrink-0 text-white/70" />
                <span>{point}</span>
              </li>
            ))}
          </ul>
        </div>
        <p className="relative text-xs text-white/60">{t.app.audience}</p>
      </aside>

      <div className="flex min-h-svh flex-col">
        <header className="flex items-center justify-between p-4 sm:px-6">
          <Brand className="lg:invisible" />
          <ThemeToggle />
        </header>
        <main className="flex flex-1 items-center justify-center px-4 pb-16 sm:px-6">
          <div className="w-full max-w-md">{children}</div>
        </main>
      </div>
    </div>
  );
}
