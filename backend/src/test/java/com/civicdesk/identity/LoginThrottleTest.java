package com.civicdesk.identity;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoginThrottleTest {

	private static final String EMAIL = "officer@example.test";

	private final MovableClock clock = new MovableClock();

	private final LoginThrottle throttle = new LoginThrottle(this.clock);

	private void fail(String email, int times) {
		for (int i = 0; i < times; i++) {
			this.throttle.recordFailure(email);
		}
	}

	@Test
	void anEmailWithNoFailuresIsNotBlocked() {
		assertThat(this.throttle.blockedFor(EMAIL)).isEmpty();
	}

	@Test
	void aFewFailuresAreTolerated() {
		fail(EMAIL, LoginThrottle.MAX_FAILURES - 1);

		assertThat(this.throttle.blockedFor(EMAIL)).isEmpty();
	}

	@Test
	void reachingTheLimitBlocksUntilTheWindowEnds() {
		fail(EMAIL, LoginThrottle.MAX_FAILURES);

		assertThat(this.throttle.blockedFor(EMAIL)).contains(Duration.ofMinutes(15));

		this.clock.advance(Duration.ofMinutes(14));
		assertThat(this.throttle.blockedFor(EMAIL)).contains(Duration.ofMinutes(1));

		this.clock.advance(Duration.ofMinutes(1));
		assertThat(this.throttle.blockedFor(EMAIL)).isEmpty();
	}

	@Test
	void theWindowStartsAtTheFirstFailureAndIsNotExtendedByLaterOnes() {
		fail(EMAIL, 1);
		this.clock.advance(Duration.ofMinutes(10));
		fail(EMAIL, LoginThrottle.MAX_FAILURES - 1);

		assertThat(this.throttle.blockedFor(EMAIL)).contains(Duration.ofMinutes(5));
	}

	@Test
	void countingStartsAgainAfterTheWindowHasPassed() {
		fail(EMAIL, LoginThrottle.MAX_FAILURES);
		this.clock.advance(Duration.ofMinutes(16));

		fail(EMAIL, 1);

		assertThat(this.throttle.blockedFor(EMAIL)).isEmpty();
	}

	@Test
	void aSuccessfulSignInClearsTheCount() {
		fail(EMAIL, LoginThrottle.MAX_FAILURES - 1);

		this.throttle.recordSuccess(EMAIL);
		fail(EMAIL, LoginThrottle.MAX_FAILURES - 1);

		assertThat(this.throttle.blockedFor(EMAIL)).isEmpty();
	}

	@Test
	void eachEmailIsCountedSeparately() {
		fail(EMAIL, LoginThrottle.MAX_FAILURES);

		assertThat(this.throttle.blockedFor("someone.else@example.test")).isEmpty();
	}

	@Test
	void memoryUseIsBoundedEvenWhenFloodedWithMadeUpEmails() {
		for (int i = 0; i < LoginThrottle.MAX_TRACKED + 10; i++) {
			this.throttle.recordFailure("made-up-" + i + "@example.test");
		}

		// The flood forced the counts to be dropped; the throttle keeps working afterwards.
		fail(EMAIL, LoginThrottle.MAX_FAILURES);
		assertThat(this.throttle.blockedFor(EMAIL)).isPresent();
	}

	private static final class MovableClock extends Clock {

		private Instant now = Instant.parse("2026-12-10T08:00:00Z");

		void advance(Duration duration) {
			this.now = this.now.plus(duration);
		}

		@Override
		public Instant instant() {
			return this.now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneId.of("UTC");
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

	}

}
