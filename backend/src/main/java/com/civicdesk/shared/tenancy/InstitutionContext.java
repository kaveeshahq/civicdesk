package com.civicdesk.shared.tenancy;

import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Says which institution the current piece of work is being done for.
 *
 * <p>Everything that keeps institutions apart reads from here: the automatic filter on
 * database queries, and the setting the database's own row-level security checks. Work that
 * is not inside {@link #run} or {@link #call} belongs to no institution and can see no
 * institution-owned data.
 *
 * <p>The institution can only be set for the duration of a block of code. There is
 * deliberately no "set" and "clear" pair: a forgotten "clear" on a reused thread would let the
 * next request act as the previous request's institution. With a block, that cannot happen.
 *
 * <p>The caller is responsible for having checked that the signed-in user really belongs to
 * the institution. This class records the decision; it does not make it.
 */
public final class InstitutionContext {

	/**
	 * Stands for "no institution" in places that cannot hold an empty value. No real
	 * institution can have this id (the database forbids it), so it never matches any data.
	 */
	public static final UUID NO_INSTITUTION = new UUID(0L, 0L);

	private static final ScopedValue<UUID> CURRENT = ScopedValue.newInstance();

	private InstitutionContext() {
	}

	/** The institution the current work is for, or empty when it is for none. */
	public static Optional<UUID> current() {
		return CURRENT.isBound() ? Optional.of(CURRENT.get()) : Optional.empty();
	}

	/** Runs {@code work} on behalf of the given institution. */
	public static void run(UUID institutionId, Runnable work) {
		call(institutionId, () -> {
			work.run();
			return null;
		});
	}

	/**
	 * Runs {@code work} on behalf of the given institution and returns its result.
	 * @throws IllegalStateException if work for a different institution is already in
	 * progress, or if a database transaction has already started
	 */
	public static <T, X extends Throwable> T call(UUID institutionId, ScopedValue.CallableOp<T, X> work) throws X {
		if (institutionId == null || NO_INSTITUTION.equals(institutionId)) {
			throw new IllegalArgumentException("A real institution id is required");
		}
		if (CURRENT.isBound()) {
			if (CURRENT.get().equals(institutionId)) {
				return work.call();
			}
			throw new IllegalStateException("Already working for institution " + CURRENT.get()
					+ "; switching to another institution inside it is not allowed");
		}
		// The institution is fixed onto a transaction when the transaction starts. Choosing
		// it afterwards would have no effect, so it is refused instead of silently ignored.
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException(
					"The institution must be chosen before the database transaction starts, not inside it");
		}
		return ScopedValue.where(CURRENT, institutionId).call(work);
	}

}
