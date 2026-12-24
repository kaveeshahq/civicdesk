package com.civicdesk.audit;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import com.civicdesk.shared.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditPeriodTest {

	private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");

	private static final LocalDate DAY = LocalDate.of(2026, 12, 24);

	@Test
	void aDayRunsFromMidnightToMidnightInSriLanka() {
		AuditPeriod period = new AuditPeriod(DAY, DAY);

		assertThat(period.start(COLOMBO)).isEqualTo(Instant.parse("2026-12-23T18:30:00Z"));
		assertThat(period.end(COLOMBO)).isEqualTo(Instant.parse("2026-12-24T18:30:00Z"));
		assertThat(period.words()).isEqualTo("2026-12-24 to 2026-12-24");
	}

	@Test
	void eitherEndMayBeLeftOpen() {
		assertThat(new AuditPeriod(null, null).start(COLOMBO)).isNull();
		assertThat(new AuditPeriod(null, null).end(COLOMBO)).isNull();
		assertThat(new AuditPeriod(null, null).words()).isEqualTo("all days");
		assertThat(new AuditPeriod(DAY, null).end(COLOMBO)).isNull();
		assertThat(new AuditPeriod(DAY, null).words()).isEqualTo("from 2026-12-24");
		assertThat(new AuditPeriod(null, DAY).start(COLOMBO)).isNull();
		assertThat(new AuditPeriod(null, DAY).words()).isEqualTo("up to 2026-12-24");
	}

	@Test
	void aPeriodCannotEndBeforeItBegins() {
		assertThatThrownBy(() -> new AuditPeriod(DAY, DAY.minusDays(1))).isInstanceOf(InvalidRequestException.class)
			.satisfies((ex) -> assertThat(((InvalidRequestException) ex).code()).isEqualTo("audit.invalid-period"));
	}

}
