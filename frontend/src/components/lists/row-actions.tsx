"use client";

import { ChevronDown, MoreHorizontal, type LucideIcon } from "lucide-react";
import { useRef } from "react";

import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

export interface RowAction {
  key: string;
  label: string;
  icon: LucideIcon;
  destructive?: boolean;
  /** Why this cannot be done. The entry stays visible, greyed out, with this under it. */
  blockedReason?: string;
  onSelect: () => void;
}

/**
 * The "…" button at the end of a row, with everything that can be done to that row. Given a
 * `label`, it is a button with those words instead, for the menu of a whole page.
 */
export function RowActions({
  name,
  label,
  actions,
}: {
  /** What the actions are for; read out with the "…" button. */
  name: string;
  label?: string;
  actions: readonly RowAction[];
}) {
  const t = useT();
  const trigger = useRef<HTMLButtonElement>(null);
  const picked = useRef(false);
  if (actions.length === 0) {
    return null;
  }
  return (
    // Not modal: the rest of the page stays readable to screen readers while the menu is
    // open, and a panel or question opened from an entry gets the focus cleanly.
    <DropdownMenu modal={false}>
      <DropdownMenuTrigger asChild>
        {label ? (
          <Button ref={trigger} variant="outline">
            {label}
            <ChevronDown aria-hidden="true" />
          </Button>
        ) : (
          <Button ref={trigger} variant="ghost" size="icon" aria-label={fill(t.common.actionsFor, { name })}>
            <MoreHorizontal aria-hidden="true" />
          </Button>
        )}
      </DropdownMenuTrigger>
      <DropdownMenuContent
        align="end"
        className="w-64"
        onCloseAutoFocus={(event) => {
          // After an entry was picked the focus is already where it belongs (see below).
          if (picked.current) {
            picked.current = false;
            event.preventDefault();
          }
        }}
      >
        {actions.map((action) => {
          const Icon = action.icon;
          return (
            <DropdownMenuItem
              key={action.key}
              variant={action.destructive ? "destructive" : "default"}
              disabled={Boolean(action.blockedReason)}
              onSelect={() => {
                // Back to the "…" button first: a panel or question opened by this entry
                // remembers it, and hands the focus back there when it closes.
                picked.current = true;
                trigger.current?.focus();
                action.onSelect();
              }}
              className="items-start gap-2 px-2 py-2"
            >
              <Icon aria-hidden="true" className="mt-0.5" />
              <span className="min-w-0">
                <span className="block">{action.label}</span>
                {action.blockedReason && <span className="block text-xs">{action.blockedReason}</span>}
              </span>
            </DropdownMenuItem>
          );
        })}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
