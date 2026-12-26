"use client";

import Link from "next/link";

import { Notice } from "@/components/notice";
import { formatDateTime } from "@/lib/format";
import { useCurrentIncidents } from "@/lib/incidents/queries";
import { placesOf } from "@/lib/incidents/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";

/** How many disruptions are named before the rest are only counted. */
const NAMED = 3;

/**
 * Says what is already known to be disrupted, where people are about to report a problem:
 * on the home page and in the form itself. Nothing at all while all is well, and nothing
 * when it cannot be loaded: reporting must never wait for it.
 */
export function DisruptionNotice({ where }: { where: "home" | "form" }) {
  const t = useT();
  const text = t.serviceStatus.notice;
  const { institutionId, can } = useWorkspace();
  const current = useCurrentIncidents(institutionId, can("institution.incident.view-current"));
  const known = current.data ?? [];

  if (known.length === 0) {
    return null;
  }
  return (
    <Notice
      tone="warning"
      title={known.length === 1 ? text.one : fill(text.many, { count: known.length })}
      className={where === "home" ? "px-4 py-3" : undefined}
    >
      <div className="space-y-1.5" data-testid="disruption-notice">
        <ul className="space-y-0.5">
          {known.slice(0, NAMED).map((item) => {
            const places = placesOf(item);
            const values = { title: item.title, places, time: formatDateTime(item.startedAt) };
            return (
              <li key={item.id} className="break-words">
                {fill(places ? text.lineAt : text.line, values)}
              </li>
            );
          })}
          {known.length > NAMED && <li>{fill(text.more, { count: known.length - NAMED })}</li>}
        </ul>
        <p>
          {where === "form" ? text.form : known.length === 1 ? text.homeOne : text.homeMany}
          {where === "home" && (
            <>
              {" "}
              <Link
                href={routes.incidents(institutionId)}
                className="rounded-sm font-medium underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
              >
                {text.see}
              </Link>
            </>
          )}
        </p>
      </div>
    </Notice>
  );
}
