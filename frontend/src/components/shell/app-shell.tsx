"use client";

import { useRef, useState, type ReactNode } from "react";
import { Menu } from "lucide-react";

import { NavList } from "@/components/shell/nav-list";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { useT } from "@/lib/messages";
import type { NavGroup } from "@/lib/navigation";

/**
 * The frame of every signed-in screen: the menu at the side, a bar on top, the page in the
 * middle. On a phone the menu folds away behind a button.
 */
export function AppShell({
  nav,
  sidebarHeader,
  mobileTitle,
  actions,
  children,
}: {
  nav: NavGroup[];
  /** What stands above the menu: which institution, or which console, this is. */
  sidebarHeader: ReactNode;
  /** The same, in a few words, for the top bar of a phone. */
  mobileTitle: string;
  /** What sits at the right of the top bar. */
  actions: ReactNode;
  children: ReactNode;
}) {
  const t = useT();
  const [menuOpen, setMenuOpen] = useState(false);
  const main = useRef<HTMLElement>(null);

  return (
    <div className="flex min-h-svh">
      {/* A button, not a link to an id: Next.js keeps earlier pages in the document, hidden, so an id could exist twice. */}
      <button
        type="button"
        onClick={() => main.current?.focus()}
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-lg focus:bg-primary focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:text-primary-foreground"
      >
        {t.app.skipToContent}
      </button>

      <aside className="sticky top-0 hidden h-svh w-64 shrink-0 flex-col border-r bg-sidebar lg:flex">
        <div className="border-b p-3">{sidebarHeader}</div>
        <div className="flex-1 overflow-y-auto p-3">
          <NavList groups={nav} />
        </div>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-14 shrink-0 items-center gap-2 border-b bg-background/85 px-3 backdrop-blur sm:px-4 lg:px-6">
          <Sheet open={menuOpen} onOpenChange={setMenuOpen}>
            <SheetTrigger asChild>
              <Button variant="ghost" size="icon" className="lg:hidden" aria-label={t.common.openMenu}>
                <Menu aria-hidden="true" />
              </Button>
            </SheetTrigger>
            <SheetContent side="left" className="w-[min(20rem,85vw)] gap-0 p-0">
              <SheetHeader className="sr-only">
                <SheetTitle>{t.common.menu}</SheetTitle>
                <SheetDescription>{mobileTitle}</SheetDescription>
              </SheetHeader>
              <div className="border-b p-3 pr-12">{sidebarHeader}</div>
              <div className="flex-1 overflow-y-auto p-3">
                <NavList groups={nav} onNavigate={() => setMenuOpen(false)} />
              </div>
            </SheetContent>
          </Sheet>
          <p className="min-w-0 flex-1 truncate text-sm font-medium lg:hidden">{mobileTitle}</p>
          <div className="hidden flex-1 lg:block" />
          <div className="flex shrink-0 items-center gap-1">{actions}</div>
        </header>

        <main ref={main} tabIndex={-1} className="flex-1 px-4 py-6 outline-none sm:px-6 lg:px-8 lg:py-8">
          <div className="mx-auto w-full max-w-6xl">{children}</div>
        </main>
      </div>
    </div>
  );
}
