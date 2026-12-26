"use client";

import Link from "next/link";

import { useWorkspace } from "@/lib/institutions/workspace";
import { routes } from "@/lib/routes";

/**
 * The number of an asset, where another record names it. It leads to the asset for those
 * who may open the register, and is plain text for everyone else.
 */
export function AssetNumber({ asset }: { asset: { id: string; assetNumber: string } }) {
  const { institutionId, can } = useWorkspace();
  if (!can("institution.asset.view")) {
    return <span className="font-mono">{asset.assetNumber}</span>;
  }
  return (
    <Link
      href={routes.asset(institutionId, asset.id)}
      className="rounded-sm font-mono font-medium text-foreground underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      {asset.assetNumber}
    </Link>
  );
}
