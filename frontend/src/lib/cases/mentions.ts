/**
 * A case's history tells of its letters and transfers in words: the note of such an entry
 * starts with the number of the letter or the transfer. The entry itself carries no link, so
 * the number is what leads to the record.
 */

const LETTER_NUMBER = /^(?:IN|OUT)-\d{4}-\d{4,}/;
const TRANSFER_NUMBER = /^TR-\d{4}-\d{4,}/;

/**
 * The number a history note starts with, and the rest of the note, for the entries that are
 * about a letter or a transfer. Anything else has no mention: a comment that happens to
 * quote a number is left as it was written.
 */
export function mentionIn(type: string, note: string | null): { number: string; rest: string } | null {
  if (!note) {
    return null;
  }
  const shape = type.startsWith("LETTER_") ? LETTER_NUMBER : type.startsWith("TRANSFER_") ? TRANSFER_NUMBER : null;
  const found = shape?.exec(note);
  return found ? { number: found[0], rest: note.slice(found[0].length) } : null;
}
