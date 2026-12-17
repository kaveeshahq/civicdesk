package com.civicdesk.correspondence;

import java.time.Clock;
import java.time.Year;
import java.time.ZoneId;
import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hands out register numbers such as {@code IN-2026-0007} and {@code OUT-2026-0012}: per
 * institution, separately for incoming and outgoing letters, in order, starting again from 1
 * each year. This is the serial number of a paper inward or outward register.
 *
 * <p>The next number is taken inside the transaction that records the letter. The database
 * row holding the counter is locked until that transaction ends, so two letters recorded at
 * the same moment can never get the same number, and one that fails to save gives its number
 * back.
 */
@Component
class RegisterNumbers {

	private static final String TAKE_NEXT = """
			INSERT INTO letter_register_number (institution_id, direction, year, last_number)
			VALUES (?, ?, ?, 1)
			ON CONFLICT (institution_id, direction, year)
			DO UPDATE SET last_number = letter_register_number.last_number + 1
			RETURNING last_number
			""";

	private final JdbcTemplate jdbcTemplate;

	private final Clock clock;

	/**
	 * @param timeZone decides which year a letter recorded around midnight on 31 December
	 * belongs to
	 */
	RegisterNumbers(JdbcTemplate jdbcTemplate, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.jdbcTemplate = jdbcTemplate;
		this.clock = Clock.system(ZoneId.of(timeZone));
	}

	/** Must be called inside the transaction that saves the letter. */
	String next(LetterDirection direction) {
		UUID institutionId = InstitutionContext.current()
			.orElseThrow(() -> new IllegalStateException("A register number can only be taken inside an institution"));
		int year = Year.now(this.clock).getValue();
		Integer number = this.jdbcTemplate.queryForObject(TAKE_NEXT, Integer.class, institutionId, direction.name(),
				year);
		return format(direction, year, number);
	}

	static String format(LetterDirection direction, int year, int number) {
		return "%s-%d-%04d".formatted(direction.registerPrefix(), year, number);
	}

}
