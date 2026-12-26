import { z } from "zod";

import type { Incident, IncidentCategory, IncidentSeverity } from "@/lib/api/types";
import { optionalText, requiredChoice, requiredText } from "@/lib/forms/rules";
import { formatDateTime, isMoment, momentToIso, toMoment } from "@/lib/format";
import { INCIDENT_CATEGORIES, INCIDENT_SEVERITIES, moreAbout } from "@/lib/incidents/rules";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";

/** The limits are the backend's own, so a slip is caught before anything is sent. */
export const TITLE_MAX = 200;
export const DESCRIPTION_MAX = 4000;
export const NOTE_MAX = 2000;
export const RESOLUTION_MAX = 4000;
export const UPDATE_MAX = 4000;
export const WITHDRAW_MAX = 500;
export const LOCATIONS_MAX = 50;

/** A clock that runs a little ahead should not make "now" count as the future. */
const SLACK_MS = 60_000;

/** A moment typed into a date-and-time field that has already come. */
export function pastMoment(requiredMessage: string, futureMessage: string) {
  return z
    .string()
    .refine((value) => isMoment(value), requiredMessage)
    .refine((value) => !isMoment(value) || new Date(value).getTime() <= Date.now() + SLACK_MS, futureMessage);
}

export function incidentSchema(t: Messages) {
  const f = t.incidents.form;
  return z.object({
    title: requiredText(t, TITLE_MAX, f.titleRequired),
    description: optionalText(t, DESCRIPTION_MAX),
    category: requiredChoice(INCIDENT_CATEGORIES, f.categoryRequired),
    severity: requiredChoice(INCIDENT_SEVERITIES, f.severityRequired),
    major: z.boolean(),
    startedAt: pastMoment(f.startedAtRequired, f.startedAtFuture),
    locationIds: z.array(z.string()).max(LOCATIONS_MAX, fill(f.tooManyLocations, { max: LOCATIONS_MAX })),
    /** The asset at fault, or empty when none is known. */
    assetId: z.string(),
  });
}

export type IncidentValues = z.infer<ReturnType<typeof incidentSchema>>;

export const INCIDENT_FIELDS = ["title", "description", "category", "severity", "major", "startedAt"] as const;

/** A new incident starts now, with nothing chosen: the form does not guess how bad it is. */
export function incidentFormValues(existing: Incident | null | undefined, now: Date = new Date()): IncidentValues {
  if (existing) {
    return {
      title: existing.title,
      description: moreAbout(existing) ?? "",
      category: existing.category,
      severity: existing.severity,
      major: existing.major,
      startedAt: toMoment(existing.startedAt),
      locationIds: existing.locations.map((location) => location.id),
      assetId: existing.asset?.id ?? "",
    };
  }
  return {
    title: "",
    description: "",
    category: "",
    severity: "",
    major: false,
    startedAt: toMoment(now),
    locationIds: [],
    assetId: "",
  };
}

export interface IncidentDetails {
  title: string;
  description: string;
  category: IncidentCategory;
  severity: IncidentSeverity;
  major: boolean;
  /** Left out for a new incident whose start was not touched: then it began now, by the backend's clock. */
  startedAt?: string;
  locationIds: string[];
  assetId: string | null;
}

/**
 * What is sent.
 *
 * @param startedAt the moment to send: the one the incident already has when the field was
 *     left alone (a field holds no seconds, and would move it), or none for a new incident
 */
export function incidentDetails(values: IncidentValues, startedAt: { touched: boolean; existing: string | null }): IncidentDetails {
  const title = values.title.trim();
  const typed = startedAt.touched ? momentToIso(values.startedAt) : null;
  const when = typed ?? startedAt.existing ?? undefined;
  return {
    title,
    // The backend wants a description; a few words are enough of one.
    description: values.description.trim() || title,
    category: values.category as IncidentCategory,
    severity: values.severity as IncidentSeverity,
    major: values.major,
    ...(when ? { startedAt: when } : {}),
    locationIds: values.locationIds,
    assetId: values.assetId || null,
  };
}

// --- it works again ----------------------------------------------------------------------

/**
 * Recording that things work again, by a workaround or for good: what helped, and since when.
 *
 * @param startedAt when the disruption began: things cannot have worked again before that
 * @param askWhen false when the moment is already known (an incident that was worked around)
 */
export function restoreSchema(t: Messages, kind: "workaround" | "resolve", startedAt: string, askWhen: boolean) {
  const r = t.incidents.restore;
  const began = new Date(startedAt).getTime();
  return z.object({
    words:
      kind === "workaround"
        ? requiredText(t, NOTE_MAX, r.workaroundRequired)
        : requiredText(t, RESOLUTION_MAX, r.resolutionRequired),
    restoredAt: askWhen
      ? pastMoment(r.whenRequired, r.whenFuture).refine(
          // A field holds whole minutes: the minute it began in still counts.
          (value) => !isMoment(value) || new Date(value).getTime() + SLACK_MS > began,
          fill(r.whenBeforeStart, { time: formatDateTime(startedAt) }),
        )
      : z.string(),
  });
}

export type RestoreValues = z.infer<ReturnType<typeof restoreSchema>>;

/**
 * The moment to send for "it works again": none when the field was left at "now" (then the
 * backend's own clock says when), otherwise what was typed. A field holds whole minutes, so
 * a moment typed within the minute the disruption began is taken as that beginning.
 */
export function restoredAtToSend(value: string, touched: boolean, startedAt: string): string | undefined {
  const typed = touched ? momentToIso(value) : null;
  if (!typed) {
    return undefined;
  }
  return new Date(typed).getTime() < new Date(startedAt).getTime() ? startedAt : typed;
}
