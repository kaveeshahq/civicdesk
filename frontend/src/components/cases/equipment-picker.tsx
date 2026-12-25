"use client";

import { useEffect, useId, useState } from "react";
import { Boxes, Search } from "lucide-react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import type { EquipmentChoice } from "@/lib/api/types";
import { ASSET_SEARCH_MIN, useAssetSearch, useMyEquipment } from "@/lib/cases/queries";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";

/** An asset from the register that a case names. */
export interface ChosenEquipment {
  id: string;
  assetNumber: string;
  description: string | null;
}

const WAIT_MS = 300;

/**
 * Chooses the piece of equipment a case is about from the asset register, so nobody has to
 * copy a serial number by hand. Everyone is offered the equipment in their own care; those
 * who may see the whole register can also search it.
 */
export function EquipmentPicker({
  chosen,
  onChoose,
  offerOwn = true,
  locked = false,
}: {
  chosen: ChosenEquipment | null;
  onChoose: (equipment: ChosenEquipment | null) => void;
  /** Offer the equipment in the person’s own care first. Not where they act for somebody else’s. */
  offerOwn?: boolean;
  /** The choice can no longer be changed: it is shown, with no way to pick another. */
  locked?: boolean;
}) {
  const t = useT();
  const f = t.cases.form;
  const id = useId();
  const { institutionId, can } = useWorkspace();
  const maySearch = can("institution.asset.view");
  const mine = useMyEquipment(institutionId, offerOwn && can("institution.asset.view-own"));
  const [text, setText] = useState("");
  const [wanted, setWanted] = useState("");
  useEffect(() => {
    const timer = setTimeout(() => setWanted(text.trim()), WAIT_MS);
    return () => clearTimeout(timer);
  }, [text]);
  const search = useAssetSearch(institutionId, wanted, maySearch && chosen === null);

  if (chosen) {
    return (
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-primary/40 bg-primary/5 p-3">
        <div className="flex min-w-0 items-start gap-3">
          <Boxes aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-primary" />
          <div className="min-w-0">
            <p className="text-xs text-muted-foreground">{f.chosenAsset}</p>
            <p className="text-sm font-medium break-words" data-testid="chosen-equipment">
              <span className="font-mono">{chosen.assetNumber}</span>
              {chosen.description && (
                <>
                  <span aria-hidden="true"> · </span>
                  {chosen.description}
                </>
              )}
            </p>
          </div>
        </div>
        {!locked && (
          <Button type="button" variant="outline" size="sm" className="h-8" onClick={() => onChoose(null)}>
            {f.removeAsset}
          </Button>
        )}
      </div>
    );
  }

  if (locked) {
    return null;
  }
  const own = (offerOwn ? (mine.data ?? []) : []).filter((asset) => asset.status !== "DISPOSED" && asset.status !== "WITHDRAWN");
  const searching = wanted.length >= ASSET_SEARCH_MIN;
  const found = searching ? (search.data ?? []) : [];
  if (own.length === 0 && !maySearch) {
    return null;
  }

  return (
    <div className="space-y-4">
      {own.length > 0 && (
        <div className="space-y-2">
          <p id={`${id}-own`} className="text-sm font-medium">
            {f.yourEquipment}
          </p>
          <ul aria-labelledby={`${id}-own`} className="space-y-2">
            {own.map((asset) => (
              <li key={asset.id}>
                <Choice asset={asset} onChoose={onChoose} />
              </li>
            ))}
          </ul>
        </div>
      )}

      {maySearch && (
        <div className="space-y-2">
          <label htmlFor={`${id}-search`} className="text-sm font-medium">
            {f.findAsset}
          </label>
          <div className="relative">
            <Search
              aria-hidden="true"
              className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground"
            />
            <Input
              id={`${id}-search`}
              type="search"
              value={text}
              onChange={(event) => setText(event.target.value)}
              onKeyDown={(event) => {
                // Enter here means "search", not "send the whole form".
                if (event.key === "Enter") {
                  event.preventDefault();
                  setWanted(text.trim());
                }
              }}
              placeholder={f.findAssetPlaceholder}
              maxLength={100}
              autoComplete="off"
              enterKeyHint="search"
              aria-describedby={`${id}-search-status`}
              className="pl-9 [&::-webkit-search-cancel-button]:hidden"
            />
          </div>
          <p id={`${id}-search-status`} role="status" className="text-sm text-muted-foreground empty:hidden">
            {!searching
              ? text.trim().length > 0
                ? f.findAssetHint
                : null
              : search.isPending
                ? f.searching
                : search.isError
                  ? f.findAssetFailed
                  : found.length === 0
                    ? f.findAssetNone
                    : null}
          </p>
          {found.length > 0 && (
            <ul aria-label={f.findAsset} className="space-y-2">
              {found.map((asset) => (
                <li key={asset.id}>
                  <Choice asset={asset} onChoose={onChoose} />
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}

function Choice({ asset, onChoose }: { asset: EquipmentChoice; onChoose: (equipment: ChosenEquipment) => void }) {
  return (
    <button
      type="button"
      onClick={() => onChoose({ id: asset.id, assetNumber: asset.assetNumber, description: asset.description })}
      className="flex w-full items-start gap-3 rounded-lg border bg-card p-3 text-left outline-none hover:border-primary/40 hover:bg-primary/5 focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      <Boxes aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
      <span className="min-w-0">
        <span className="block text-sm font-medium break-words">{asset.description}</span>
        <span className="block text-xs text-muted-foreground">
          <span className="font-mono">{asset.assetNumber}</span>
          {asset.serialNumber && (
            <>
              <span aria-hidden="true"> · </span>
              {asset.serialNumber}
            </>
          )}
        </span>
      </span>
    </button>
  );
}
