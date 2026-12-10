package com.civicdesk.accesscontrol;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists the institutions a person is an active member of, so that after signing in they can
 * choose which one to work in.
 *
 * <p>This is the one question about memberships that is asked without an institution being
 * set, because its purpose is to find out which institutions there are to choose from. It is
 * answered with plain SQL: the usual Hibernate filter would limit it to "no institution" and
 * return nothing. The database still guards it. Its row-level security lets a signed-in
 * person read their own membership rows and nobody else's, so even a mistake in this query
 * could not reveal another person's memberships.
 */
@Service
class MyInstitutionsQuery {

	private final JdbcTemplate jdbcTemplate;

	MyInstitutionsQuery(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Transactional(readOnly = true)
	List<MyInstitution> forUser(UUID userId) {
		return this.jdbcTemplate.query("""
				SELECT i.id, i.code, i.name, i.status
				  FROM institution_membership m
				  JOIN institution i ON i.id = m.institution_id
				 WHERE m.user_id = ?
				   AND m.status = 'ACTIVE'
				 ORDER BY i.name
				""", (rs, rowNum) -> new MyInstitution(rs.getObject("id", UUID.class), rs.getString("code"),
				rs.getString("name"), rs.getString("status")), userId);
	}

	/** @param status the institution's status; only an {@code ACTIVE} one can be entered */
	record MyInstitution(UUID id, String code, String name, String status) {
	}

}
