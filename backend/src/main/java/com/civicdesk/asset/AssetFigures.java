package com.civicdesk.asset;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Numbers about the asset register of the current institution, for reports.
 *
 * <p><strong>Nothing here asks who is reading.</strong> Whoever uses it decides which assets
 * the reader may count and says so with the department and location: a reader who sees only
 * their department's equipment must be given that department. Either may be {@code null},
 * which means "any".
 *
 * <p>An asset belongs to the department it is given out to <em>now</em>, and to the location
 * it is kept at now. That goes for its maintenance too: work done on a printer shows under
 * the department that has the printer today.
 */
public interface AssetFigures {

	/** Every asset that was not withdrawn, disposed ones included. */
	List<AssetTally> inventory(UUID departmentId, UUID locationId);

	/**
	 * Where the warranties of the assets still in the register stand.
	 * @param today the day to judge them on
	 * @param soonUntil the last day that still counts as "ending soon"
	 */
	WarrantyTally warranties(LocalDate today, LocalDate soonUntil, UUID departmentId, UUID locationId);

	/** The maintenance work done from the first day to the last, both included. */
	List<MaintenanceTally> maintenance(LocalDate from, LocalDate to, UUID departmentId, UUID locationId);

}
