/**
 * A case's history tells of its letters, transfers and incident in words: the note of such an
 * entry starts with the number of the letter, the transfer or the incident. The entry itself carries no link, so
 * the number is what leads to the record.
 */

const LETTER_NUMBER = /^(?:IN|OUT)-\d{4}-\d{4,}/;
const TRANSFER_NUMBER = /^TR-\d{4}-\d{4,}/;
const INCIDENT_NUMBER = /^INC-\d{4}-\d{4,}/;

/**
 * The number a history note starts with, and the rest of the note, for the entries that are
 * about a letter, a transfer or an incident. Anything else has no mention: a comment that happens to
 * quote a number is left as it was written.
 */
export function mentionIn(type: string, note: string | null): { number: string; rest: string } | null {
  if (!note) {
    return null;
  }
  const shape = type.startsWith("LETTER_")
    ? LETTER_NUMBER
    : type.startsWith("TRANSFER_")
      ? TRANSFER_NUMBER
      : type.startsWith("INCIDENT_")
        ? INCIDENT_NUMBER
        : null;
  const found = shape?.exec(note);
  return found ? { number: found[0], rest: note.slice(found[0].length) } : null;
}
