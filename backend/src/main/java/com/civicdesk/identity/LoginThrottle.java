package com.civicdesk.identity;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Slows down password guessing. After {@value #MAX_FAILURES} failed sign-ins for the same
 * email within {@value #WINDOW_MINUTES} minutes, further attempts for that email are refused
 * until the window ends, even with the right password.
 *
 * <p>Attempts are counted per email, including emails that have no account, so the response
 * does not reveal which emails exist.
 *
 * <p>Known limits, accepted for now:
 * <ul>
 * <li>Counts are kept in memory. They reset on restart and are not shared between several
 * running copies of the application.</li>
 * <li>Someone who knows an email address can keep that account locked out by failing on
 * purpose. Limiting by network address as well would help, but is only trustworthy once the
 * application knows the real client address behind the reverse proxy (deployment phase).</li>
 * </ul>
 */
@Component
class LoginThrottle {

	static final int MAX_FAILURES = 5;

	static final int WINDOW_MINUTES = 15;

	/** Upper bound on tracked emails, so a flood of made-up addresses cannot exhaust memory. */
	static final int MAX_TRACKED = 50_000;

	private static final Duration WINDOW = Duration.ofMinutes(WINDOW_MINUTES);

	private final Map<String, Failures> failuresByEmail = new ConcurrentHashMap<>();

	private final Clock clock;

	LoginThrottle() {
		this(Clock.systemUTC());
	}

	LoginThrottle(Clock clock) {
		this.clock = clock;
	}

	/** How long sign-in for this email is still blocked, or empty if it may be attempted. */
	Optional<Duration> blockedFor(String email) {
		Failures failures = this.failuresByEmail.get(email);
		Instant now = this.clock.instant();
		if (failures == null || failures.expiredAt(now) || failures.count() < MAX_FAILURES) {
			return Optional.empty();
		}
		return Optional.of(Duration.between(now, failures.windowEnd()));
	}

	void recordFailure(String email) {
		Instant now = this.clock.instant();
		if (this.failuresByEmail.size() >= MAX_TRACKED) {
			this.failuresByEmail.values().removeIf((failures) -> failures.expiredAt(now));
			if (this.failuresByEmail.size() >= MAX_TRACKED) {
				// Still full of live entries: an attack on memory. Dropping the counts is the
				// lesser harm compared with running out of memory.
				this.failuresByEmail.clear();
			}
		}
		this.failuresByEmail.merge(email, new Failures(now.plus(WINDOW), 1),
				(existing, first) -> existing.expiredAt(now) ? first : existing.oneMore());
	}

	void recordSuccess(String email) {
		this.failuresByEmail.remove(email);
	}

	private record Failures(Instant windowEnd, int count) {

		boolean expiredAt(Instant now) {
			return !now.isBefore(this.windowEnd);
		}

		Failures oneMore() {
			return new Failures(this.windowEnd, this.count + 1);
		}

	}

}
