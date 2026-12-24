"use client";

import { useId } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { cn } from "cn";

import { useT } from "@/lib/messages";
import type { NavGroup } from "@/lib/navigation";
import { isCurrentPath } from "@/lib/routes";

/** The menu. The entry for the page being looked at is marked, for the eye and for screen readers. */
export function NavList({ groups, onNavigate }: { groups: NavGroup[]; onNavigate?: () => void }) {
  const t = useT();
  const pathname = usePathname();
  // The menu is on the page twice on a phone (folded away and in its drawer), so ids are made per copy.
  const id = useId();
  return (
    <nav aria-label={t.nav.main} className="flex flex-col gap-5">
      {groups.map((group) => (
        <div key={group.key} className="flex flex-col gap-1">
          {group.label && (
            <p
              id={`${id}-${group.key}`}
              className="px-3 pb-1 text-xs font-medium tracking-wide text-muted-foreground uppercase"
            >
              {group.label}
            </p>
          )}
          <ul className="flex flex-col gap-0.5" aria-labelledby={group.label ? `${id}-${group.key}` : undefined}>
            {group.items.map((item) => {
              const current = isCurrentPath(pathname, item.href, item.exact);
              const Icon = item.icon;
              return (
                <li key={item.key}>
                  <Link
                    href={item.href}
                    onClick={onNavigate}
                    aria-current={current ? "page" : undefined}
                    data-nav={item.key}
                    className={cn(
                      "flex min-h-10 items-center gap-3 rounded-lg px-3 py-2 text-sm transition-colors outline-none focus-visible:ring-3 focus-visible:ring-ring/50",
                      current
                        ? "bg-sidebar-accent font-medium text-sidebar-accent-foreground"
                        : "text-foreground/80 hover:bg-muted hover:text-foreground",
                    )}
                  >
                    <Icon aria-hidden="true" className={cn("size-[1.1rem] shrink-0", !current && "text-muted-foreground")} />
                    <span className="truncate">{item.label}</span>
                  </Link>
                </li>
              );
            })}
          </ul>
        </div>
      ))}
    </nav>
  );
}
