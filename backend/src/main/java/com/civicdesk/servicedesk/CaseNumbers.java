package com.civicdesk.servicedesk;

import java.time.Clock;
import java.time.Year;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hands out case numbers such as {@code IT-2026-0042}: per institution, in order, starting
 * again from 1 each year.
 *
 * <p>The next number is taken inside the transaction that creates the case. The database row
 * holding the counter is locked until that transaction ends, so two cases created at the same
 * moment can never get the same number, and a case that fails to save gives its number back.
 */
@Component
class CaseNumbers {

	private static final String TAKE_NEXT = """
			INSERT INTO service_case_number (institution_id, year, last_number)
			VALUES (?, ?, 1)
			ON CONFLICT (institution_id, year)
			DO UPDATE SET last_number = service_case_number.last_number + 1
			RETURNING last_number
			""";

	private final JdbcTemplate jdbcTemplate;

	private final Clock clock;

	/**
	 * @param timeZone decides which year a case reported around midnight on 31 December
	 * belongs to
	 */
	CaseNumbers(JdbcTemplate jdbcTemplate, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.jdbcTemplate = jdbcTemplate;
		this.clock = Clock.system(ZoneId.of(timeZone));
	}

	/** Must be called inside the transaction that saves the case. */
	String next() {
		UUID institutionId = InstitutionContext.current()
			.orElseThrow(() -> new IllegalStateException("A case number can only be taken inside an institution"));
		int year = Year.now(this.clock).getValue();
		Integer number = this.jdbcTemplate.queryForObject(TAKE_NEXT, Integer.class, institutionId, year);
		return format(year, number);
	}

	static String format(int year, int number) {
		return "IT-%d-%04d".formatted(year, number);
	}

}
