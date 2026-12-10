package com.civicdesk;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Helpers for integration tests. All tests share one database and rows are never deleted, so
 * every test makes its own data with names nobody else uses.
 */
public final class TestData {

	private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

	private TestData() {
	}

	/** A valid institution code that no other test will produce, such as {@code T-QWKZPMRA}. */
	public static String uniqueInstitutionCode() {
		StringBuilder code = new StringBuilder("T-");
		for (int i = 0; i < 10; i++) {
			code.append(LETTERS.charAt(ThreadLocalRandom.current().nextInt(LETTERS.length())));
		}
		return code.toString();
	}

	/** The password of every account made by {@link #insertAccount}. */
	public static final String USER_PASSWORD = "ordinary-user-password";

	/**
	 * Creates an account that can sign in with {@link #USER_PASSWORD} but has been granted
	 * nothing, and returns its email.
	 */
	public static String insertAccount(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder, boolean enabled) {
		String email = "user-" + UUID.randomUUID() + "@civicdesk.test";
		jdbcTemplate.update(
				"INSERT INTO user_account (email, display_name, password_hash, enabled) VALUES (?, ?, ?, ?)", email,
				"Ordinary User", passwordEncoder.encode(USER_PASSWORD), enabled);
		return email;
	}

	/** Makes an existing account a Platform Administrator. */
	public static void grantPlatformAdmin(JdbcTemplate jdbcTemplate, String email) {
		jdbcTemplate.update("""
				INSERT INTO platform_admin (user_id, granted_by)
				VALUES ((SELECT id FROM user_account WHERE email = ?), ?)
				""", email, adminId(jdbcTemplate));
	}

	/** The id of the Platform Administrator created at startup. */
	public static UUID adminId(JdbcTemplate jdbcTemplate) {
		return jdbcTemplate.queryForObject("SELECT id FROM user_account WHERE email = ?", UUID.class,
				PostgresTestDatabase.ADMIN_EMAIL);
	}

	/** Inserts an institution directly and returns its id. */
	public static UUID insertInstitution(JdbcTemplate jdbcTemplate, String status) {
		UUID admin = adminId(jdbcTemplate);
		String code = uniqueInstitutionCode();
		return jdbcTemplate.queryForObject("""
				INSERT INTO institution (code, name, institution_type, status, created_by, updated_by)
				VALUES (?, ?, 'OTHER', ?, ?, ?)
				RETURNING id
				""", UUID.class, code, "Test institution " + code, status, admin, admin);
	}

}
