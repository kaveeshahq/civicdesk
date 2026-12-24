/**
 * Knows whether somebody is actually using this browser tab.
 *
 * The backend signs a person out after a while without requests. A screen that keeps asking
 * for news every minute would keep that session alive for as long as the tab stays open,
 * also overnight on an unattended computer. So background checks only run while the person
 * has done something recently, and stop when they walk away.
 */

/** Background checks go on for this long after the last sign of life. */
export const ACTIVE_WINDOW_MS = 5 * 60_000;

/** How long the backend keeps a session without a request. */
export const SESSION_IDLE_MS = sessionIdleMinutes(process.env.NEXT_PUBLIC_SESSION_IDLE_MINUTES) * 60_000;

export function sessionIdleMinutes(configured: string | undefined): number {
  const minutes = Number(configured);
  return Number.isFinite(minutes) && minutes >= 1 ? minutes : 30;
}

export function isRecentlyActive(lastActivityAt: number, now: number, windowMs = ACTIVE_WINDOW_MS): boolean {
  return now - lastActivityAt < windowMs;
}

/**
 * Whether the session has certainly ended on the backend: more time than it allows has gone
 * by since this tab last asked it for anything. Asking earlier would itself keep the session
 * alive, so the app only checks once this says yes.
 */
export function sessionSurelyOver(lastRequestAt: number, now: number, idleMs = SESSION_IDLE_MS): boolean {
  return lastRequestAt > 0 && now - lastRequestAt > idleMs + 15_000;
}

let lastActivityAt = 0;
let listening = false;

function noteActivity() {
  lastActivityAt = Date.now();
}

/** Starts watching for signs of life. Safe to call more than once. */
export function watchActivity(): void {
  if (listening || typeof window === "undefined") {
    return;
  }
  listening = true;
  // Opening the page counts as a sign of life.
  lastActivityAt = Date.now();
  const options: AddEventListenerOptions = { passive: true, capture: true };
  for (const event of ["pointerdown", "keydown", "wheel", "touchstart"]) {
    window.addEventListener(event, noteActivity, options);
  }
}

/** Whether the person has used this tab recently and it is in front of them. */
export function personIsActive(): boolean {
  if (typeof document !== "undefined" && document.visibilityState === "hidden") {
    return false;
  }
  return isRecentlyActive(lastActivityAt, Date.now());
}
