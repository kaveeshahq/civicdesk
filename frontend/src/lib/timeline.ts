import type { ActivityEntry } from "@/lib/api/types";
import { fill } from "@/lib/messages/fill";

/**
 * The timeline of an incident or a problem, told in sentences. Both keep the same kind of
 * entries, so both are read the same way.
 */

export interface TimelineWords {
  someone: string;
  /** A sentence per kind of entry, with `{actor}` for who did it. */
  types: Record<string, string>;
  /** A sentence per move between stages: by `FROM>TO` first, then by the stage reached alone. */
  moves: Record<string, string>;
  unknown: string;
}

export interface TimelineLine {
  /** An update is something a person wrote; everything else is something that happened. */
  kind: "update" | "event";
  /** Who wrote the update, or the whole sentence of what happened. */
  sentence: string;
  note: string | null;
}

/** One entry as a sentence ("Nimal Silva started looking into it"), and what was written along with it. */
export function describeActivity(entry: ActivityEntry, words: TimelineWords): TimelineLine {
  const actor = entry.actor?.displayName ?? words.someone;
  const note = entry.note?.trim() ? entry.note.trim() : null;
  if (entry.type === "UPDATE") {
    return { kind: "update", sentence: actor, note };
  }
  const template =
    entry.type === "STATUS_CHANGED"
      ? (words.moves[`${entry.fromStatus ?? ""}>${entry.toStatus ?? ""}`] ?? words.moves[entry.toStatus ?? ""])
      : words.types[entry.type];
  return { kind: "event", sentence: fill(template ?? words.unknown, { actor }), note };
}

const RECORD_NUMBER = /^(?:[A-Z]{2,4}-\d{4}-\d{3,}|AST-\d{3,})/;

/**
 * The number a note starts with, and the rest of it, for the entries that name a case, an
 * incident or an asset ("IT-2026-0042: No internet", "AST-0107: Power supply (line 1)"). The
 * entry itself carries no link, so the number is what leads to the record. An update that
 * happens to quote a number is left as written.
 */
export function numberIn(type: string, note: string | null): { number: string; rest: string } | null {
  if (!note || !/^(?:(?:CASE|INCIDENT)_(?:LINKED|UNLINKED)|ASSET_REGISTERED)$/.test(type)) {
    return null;
  }
  const found = RECORD_NUMBER.exec(note);
  return found ? { number: found[0], rest: note.slice(found[0].length) } : null;
}
