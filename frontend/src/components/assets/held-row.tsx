"use client";

import type { ReactNode } from "react";
import Link from "next/link";

import { AssetStatusBadge, AssetIcon } from "@/components/assets/asset-badges";
import type { HeldAsset } from "@/lib/api/types";
import { placeSentence } from "@/lib/assets/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/**
 * A piece of equipment somebody holds, as its holder or their department sees it: what it
 * is, where it is, and since when. Nothing about what it cost.
 */
export function HeldRow({
  item,
  href,
  who,
  since,
  action,
}: {
  item: HeldAsset;
  /** The page of the asset, for someone who may open the register. */
  href?: string | null;
  /** Who holds it, where that is not the reader. */
  who?: string;
  /** Since when, in words. */
  since: string;
  action?: ReactNode;
}) {
  const t = useT();
  const name = <span className="text-sm font-semibold break-words text-pretty">{item.description}</span>;
  return (
    <div className="flex flex-wrap items-start gap-x-4 gap-y-3 px-4 py-3.5" data-testid="held-asset">
      <div className="flex min-w-0 flex-1 basis-64 items-start gap-3">
        <span
          aria-hidden="true"
          className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
        >
          <AssetIcon category={item.category} className="size-[1.15rem]" />
        </span>
        <div className="min-w-0 flex-1 space-y-1">
          <p className="flex flex-wrap items-start gap-x-3 gap-y-1.5">
            {href ? (
              <Link
                href={href}
                className="min-w-0 rounded-sm underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
              >
                {name}
              </Link>
            ) : (
              name
            )}
            {/* "In use" is what one expects of equipment one holds; anything else is worth saying. */}
            {item.status !== "IN_USE" && <AssetStatusBadge status={item.status} />}
          </p>
          <p className="text-sm break-words text-muted-foreground">
            {who && (
              <>
                {who}
                <span aria-hidden="true"> · </span>
              </>
            )}
            {placeSentence(item, t.assets.where)}
          </p>
          <p className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
            <span className="font-mono">{item.assetNumber}</span>
            {item.serialNumber && (
              <>
                <span aria-hidden="true">·</span>
                <span className="break-all">{fill(t.assets.row.serial, { number: item.serialNumber })}</span>
              </>
            )}
            <span aria-hidden="true">·</span>
            <span>{since}</span>
          </p>
        </div>
      </div>
      {action && <div className="shrink-0 pl-12 sm:pl-0">{action}</div>}
    </div>
  );
}
