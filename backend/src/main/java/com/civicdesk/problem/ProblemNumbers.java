package com.civicdesk.problem;

import java.time.Clock;
import java.time.Year;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hands out problem numbers such as {@code PRB-2026-0003}: per institution, in order, starting
 * again from 1 each year.
 *
 * <p>The next number is taken inside the transaction that records the problem. The database
 * row holding the counter is locked until that transaction ends, so two problems recorded at
 * the same moment can never get the same number, and one that fails to save gives its number
 * back.
 */
@Component
class ProblemNumbers {

	private static final String TAKE_NEXT = """
			INSERT INTO problem_number (institution_id, year, last_number)
			VALUES (?, ?, 1)
			ON CONFLICT (institution_id, year)
			DO UPDATE SET last_number = problem_number.last_number + 1
			RETURNING last_number
			""";

	private final JdbcTemplate jdbcTemplate;

	private final Clock clock;

	/**
	 * @param timeZone decides which year a problem recorded around midnight on 31 December
	 * belongs to
	 */
	ProblemNumbers(JdbcTemplate jdbcTemplate, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.jdbcTemplate = jdbcTemplate;
		this.clock = Clock.system(ZoneId.of(timeZone));
	}

	/** Must be called inside the transaction that saves the problem. */
	String next() {
		UUID institutionId = InstitutionContext.current()
			.orElseThrow(() -> new IllegalStateException("A problem number can only be taken inside an institution"));
		int year = Year.now(this.clock).getValue();
		Integer number = this.jdbcTemplate.queryForObject(TAKE_NEXT, Integer.class, institutionId, year);
		return format(year, number);
	}

	static String format(int year, int number) {
		return "PRB-%d-%04d".formatted(year, number);
	}

}
