"use client";

import { PackagePlus } from "lucide-react";

import { AssetNumber } from "@/components/assets/asset-number";
import { DetailCard } from "@/components/detail";
import { Button } from "@/components/ui/button";
import type { ProcurementItem, ProcurementRequest } from "@/lib/api/types";
import { formatRupees } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { lineLeft } from "@/lib/procurement/rules";

/**
 * What a request asks for, line by line, with what each comes to and the total. Once it has
 * arrived, each line also says how many of its pieces are in the asset register, lists them,
 * and offers to enter the next one.
 */
export function ItemsCard({
  item,
  mayChange,
  onRegister,
}: {
  item: ProcurementRequest;
  /** This person may still change the draft: an empty request tells them how. */
  mayChange: boolean;
  /** Enters a piece of a line in the asset register; null when that is not this person's to do, or not yet. */
  onRegister: ((line: ProcurementItem) => void) | null;
}) {
  const t = useT();
  const text = t.procurement.items;
  // From the day it arrived, a line says how far it is into the register.
  const arrived = item.status === "RECEIVED" || item.status === "CLOSED";

  return (
    <DetailCard title={text.title} count={item.items.length} flush testId="procurement-items">
      {item.items.length === 0 ? (
        <p className="px-4 py-4 text-sm leading-relaxed text-muted-foreground sm:px-5">
          {mayChange ? text.empty : text.emptyReader}
        </p>
      ) : (
        <>
          {onRegister && (
            <p className="border-b bg-muted/30 px-4 py-3 text-sm leading-relaxed text-muted-foreground sm:px-5">
              {text.registerHint}
            </p>
          )}
          <ol className="divide-y">
            {item.items.map((line) => {
              const assets = item.registeredAssets.filter((asset) => asset.lineNumber === line.lineNumber);
              return (
                <li key={line.lineNumber} className="space-y-2 px-4 py-3.5 sm:px-5" data-testid="procurement-item">
                  <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
                    <p className="min-w-0 text-sm font-medium break-words">
                      <span className="sr-only">{fill(text.line, { number: line.lineNumber })}: </span>
                      {line.description}
                    </p>
                    <p className="text-sm font-semibold tabular-nums">
                      <span className="sr-only">{text.comesTo}: </span>
                      {formatRupees(line.estimatedTotal)}
                    </p>
                  </div>
                  <p className="text-xs text-muted-foreground tabular-nums">
                    {fill(text.each, { quantity: line.quantity, price: formatRupees(line.estimatedUnitPrice) })}
                  </p>
                  {arrived && (
                    <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 pt-1">
                      <p className="text-sm" data-testid="procurement-item-entered">
                        {fill(text.entered, { entered: line.registeredCount, asked: line.quantity })}
                      </p>
                      {onRegister && lineLeft(line) > 0 && (
                        <Button
                          size="sm"
                          variant="outline"
                          className="h-8"
                          aria-label={fill(text.enterNamed, { what: line.description })}
                          onClick={() => onRegister(line)}
                        >
                          <PackagePlus aria-hidden="true" />
                          {text.enter}
                        </Button>
                      )}
                    </div>
                  )}
                  {assets.length > 0 && (
                    <ul className="space-y-1 border-l-2 border-emerald-400 pl-3 dark:border-emerald-700" aria-label={text.registered}>
                      {assets.map((asset) => (
                        <li key={asset.id} className="text-sm break-words" data-testid="registered-asset">
                          {asset.assetNumber ? (
                            <AssetNumber asset={{ id: asset.id, assetNumber: asset.assetNumber }} />
                          ) : null}
                          {asset.description && (
                            <>
                              <span aria-hidden="true"> · </span>
                              {asset.description}
                            </>
                          )}
                        </li>
                      ))}
                    </ul>
                  )}
                </li>
              );
            })}
          </ol>
          <p className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1 border-t bg-muted/30 px-4 py-3 sm:px-5">
            <span className="text-sm font-medium">{text.estimatedTotal}</span>
            <span className="text-base font-semibold tabular-nums" data-testid="procurement-total">
              {formatRupees(item.estimatedTotal)}
            </span>
          </p>
        </>
      )}
    </DetailCard>
  );
}
