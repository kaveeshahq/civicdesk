package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Numbers about the cases of the current institution, for reports.
 *
 * <p><strong>Nothing here asks who is reading.</strong> Whoever uses it decides which cases
 * the reader may count and says so with the department and location: a reader who sees only
 * their department's cases must be given that department. Either may be {@code null}, which
 * means "any".
 *
 * <p>Times are half-open: from the first moment, up to but not including the second.
 */
public interface CaseFigures {

	/** The cases reported in the given time, whatever became of them. */
	List<CaseTally> reported(Instant from, Instant until, UUID departmentId, UUID locationId);

	/** The cases that are neither closed nor cancelled now. */
	List<CaseTally> open(UUID departmentId, UUID locationId);

	/** When each case that is open now was reported, the longest waiting first. */
	List<Instant> openSince(UUID departmentId, UUID locationId);

	/** The same cases in three numbers. */
	CaseSummary summary(UUID departmentId, UUID locationId);

	/** Every case closed in the given time. Cancelled cases are never among them. */
	List<ClosedCase> closed(Instant from, Instant until, UUID departmentId, UUID locationId);

	/** The equipment repairs reported in the given time, leaving out those that were cancelled. */
	List<CaseTally> breakdowns(Instant from, Instant until, UUID departmentId, UUID locationId);

	/**
	 * The assets those repairs named most often, the most first. Repairs that name no asset are
	 * not counted here.
	 * @param limit how many assets at most
	 */
	List<RepairedAsset> mostRepaired(Instant from, Instant until, UUID departmentId, UUID locationId, int limit);

}
