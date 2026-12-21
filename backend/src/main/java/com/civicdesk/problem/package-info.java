/**
 * Problems: the cause behind trouble that keeps coming back.
 *
 * <p>An incident is over when things work again. A problem is over when the trouble will not
 * come back: its root cause is found, and something is done about it. A problem gathers the
 * incidents and cases it is behind, says what to do meanwhile, can be marked as a known issue
 * for IT staff to recognise, and carries the corrective actions: what is to be done, by whom
 * and by when.
 *
 * <p>This module also points out where trouble repeats: assets that case after case is
 * reported about, and locations where the same kind of incident keeps happening. Nothing is
 * stored for that; it is worked out from the cases and incidents each time.
 *
 * <p>Incidents and cases know nothing of problems. This module asks about them through what
 * their own modules offer, and answers the asset register when it asks which problems are
 * about an asset.
 *
 * <p>Everything here is owned by one institution.
 */
package com.civicdesk.problem;
