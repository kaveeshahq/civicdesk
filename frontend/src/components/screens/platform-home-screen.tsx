"use client";

import Link from "next/link";

import { PageHeader } from "@/components/page-header";
import { useT } from "@/lib/messages";
import { navSections, platformNav } from "@/lib/navigation";

/** The first screen of the platform console: the places a Platform Administrator can go. */
export function PlatformHomeScreen() {
  const t = useT();
  const sections = navSections(platformNav(t));
  return (
    <>
      <PageHeader title={t.platform.title} description={t.platform.subtitle} />
      <ul className="grid gap-3 sm:grid-cols-2">
        {sections.map((section) => {
          const Icon = section.icon;
          return (
            <li key={section.key}>
              <Link
                href={section.href}
                className="flex h-full gap-3 rounded-xl border bg-card p-4 transition-colors outline-none hover:border-primary/40 hover:bg-accent/40 focus-visible:ring-3 focus-visible:ring-ring/50"
              >
                <span
                  aria-hidden="true"
                  className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
                >
                  <Icon className="size-5" />
                </span>
                <span className="min-w-0 space-y-1">
                  <span className="block text-sm font-semibold">{section.label}</span>
                  <span className="block text-sm leading-relaxed text-muted-foreground">{section.description}</span>
                </span>
              </Link>
            </li>
          );
        })}
      </ul>
    </>
  );
}
