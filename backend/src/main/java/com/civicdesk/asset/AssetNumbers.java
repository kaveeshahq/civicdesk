package com.civicdesk.asset;

import java.util.UUID;

import com.civicdesk.shared.tenancy.InstitutionContext;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hands out asset numbers such as {@code AST-0042}: per institution, in order. Unlike case and
 * transfer numbers they do not start again each year, because a piece of equipment is kept
 * for many years and its number should not suggest otherwise.
 *
 * <p>The next number is taken inside the transaction that registers the asset. The database
 * row holding the counter is locked until that transaction ends, so two assets registered at
 * the same moment can never get the same number, and one that fails to save gives its number
 * back.
 */
@Component
class AssetNumbers {

	private static final String TAKE_NEXT = """
			INSERT INTO asset_number (institution_id, last_number)
			VALUES (?, 1)
			ON CONFLICT (institution_id)
			DO UPDATE SET last_number = asset_number.last_number + 1
			RETURNING last_number
			""";

	private final JdbcTemplate jdbcTemplate;

	AssetNumbers(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/** Must be called inside the transaction that saves the asset. */
	String next() {
		UUID institutionId = InstitutionContext.current()
			.orElseThrow(() -> new IllegalStateException("An asset number can only be taken inside an institution"));
		Integer number = this.jdbcTemplate.queryForObject(TAKE_NEXT, Integer.class, institutionId);
		return format(number);
	}

	static String format(int number) {
		return "AST-%04d".formatted(number);
	}

}
