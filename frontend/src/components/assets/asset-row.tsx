"use client";

import Link from "next/link";

import { AssetStatusBadge, ConditionBadge, WarrantyBadge, AssetIcon } from "@/components/assets/asset-badges";
import { Skeleton } from "@/components/ui/skeleton";
import type { Asset } from "@/lib/api/types";
import { inRegister } from "@/lib/assets/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";

/**
 * One asset in the register: what it is, who holds it, and where it is. The whole row is a
 * link to the asset.
 */
export function AssetRow({ institutionId, item }: { institutionId: string; item: Asset }) {
  const t = useT();
  const text = t.assets.row;
  const here = inRegister(item.status);
  const holder = item.assignment?.holder?.name ?? item.assignment?.department?.name ?? null;
  const place = item.away
    ? fill(item.away.state === "IN_TRANSIT" ? text.onItsWay : text.awayAt, { place: item.away.place })
    : (item.location?.name ?? null);

  return (
    <Link
      href={routes.asset(institutionId, item.id)}
      data-testid="asset-row"
      className="flex items-start gap-3 px-4 py-3.5 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
    >
      <span
        aria-hidden="true"
        className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
      >
        <AssetIcon category={item.category} className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
          <span className="min-w-0 text-sm font-semibold break-words text-pretty">{item.description}</span>
          <span className="flex flex-wrap items-center gap-1.5">
            {here && item.condition !== "GOOD" && <ConditionBadge condition={item.condition} />}
            {here && <WarrantyBadge warrantyUntil={item.warrantyUntil} />}
            <AssetStatusBadge status={item.status} />
          </span>
        </span>
        {here && (
          <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-sm break-words text-muted-foreground">
            <span>
              {holder ?? text.nobody}
              {item.assignment?.holder && item.assignment.department && ` (${item.assignment.department.name})`}
            </span>
            {place && (
              <>
                <span aria-hidden="true">·</span>
                <span>{place}</span>
              </>
            )}
          </span>
        )}
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          <span className="font-mono">{item.assetNumber}</span>
          <span aria-hidden="true">·</span>
          <span>{t.assetCategories[item.category] ?? item.category}</span>
          {item.inventoryNumber && (
            <>
              <span aria-hidden="true">·</span>
              <span className="break-all">{fill(text.inventory, { number: item.inventoryNumber })}</span>
            </>
          )}
          {item.serialNumber && (
            <>
              <span aria-hidden="true">·</span>
              <span className="break-all">{fill(text.serial, { number: item.serialNumber })}</span>
            </>
          )}
        </span>
      </span>
    </Link>
  );
}

/** A grey row in the shape of an asset, shown while a short list loads. */
export function AssetRowSkeleton() {
  return (
    <div className="flex items-start gap-3 px-4 py-3.5">
      <Skeleton className="size-9 rounded-lg" />
      <div className="flex-1 space-y-2">
        <Skeleton className="h-4 w-2/3" />
        <Skeleton className="h-3 w-1/3" />
      </div>
    </div>
  );
}
