package com.civicdesk.procurement;

import java.time.Clock;
import java.time.Year;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hands out request numbers such as {@code PR-2026-0003}: per institution, in order, starting
 * again from 1 each year.
 *
 * <p>The next number is taken inside the transaction that writes the request down. The database
 * row holding the counter is locked until that transaction ends, so two requests written at
 * the same moment can never get the same number, and one that fails to save gives its number
 * back.
 */
@Component
class ProcurementNumbers {

	private static final String TAKE_NEXT = """
			INSERT INTO procurement_request_number (institution_id, year, last_number)
			VALUES (?, ?, 1)
			ON CONFLICT (institution_id, year)
			DO UPDATE SET last_number = procurement_request_number.last_number + 1
			RETURNING last_number
			""";

	private final JdbcTemplate jdbcTemplate;

	private final Clock clock;

	/**
	 * @param timeZone decides which year a request written around midnight on 31 December
	 * belongs to
	 */
	ProcurementNumbers(JdbcTemplate jdbcTemplate, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.jdbcTemplate = jdbcTemplate;
		this.clock = Clock.system(ZoneId.of(timeZone));
	}

	/** Must be called inside the transaction that saves the request. */
	String next() {
		UUID institutionId = InstitutionContext.current()
			.orElseThrow(() -> new IllegalStateException("A request number can only be taken inside an institution"));
		int year = Year.now(this.clock).getValue();
		Integer number = this.jdbcTemplate.queryForObject(TAKE_NEXT, Integer.class, institutionId, year);
		return format(year, number);
	}

	static String format(int year, int number) {
		return "PR-%d-%04d".formatted(year, number);
	}

}
