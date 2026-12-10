package com.civicdesk.organization;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.civicdesk.shared.error.InvalidRequestException;
import jakarta.persistence.criteria.Predicate;
import org.hibernate.exception.ConstraintViolationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

/** Query and error-handling helpers shared by departments and locations. */
final class UnitSupport {

	static final Set<String> SORTABLE_FIELDS = Set.of("code", "name", "createdAt", "updatedAt");

	private UnitSupport() {
	}

	/**
	 * @param active only active ones ({@code true}), only inactive ones ({@code false}), or
	 * both ({@code null})
	 * @param search only those whose name or code contains this text, ignoring case
	 */
	static <T extends OrganizationalUnit> Specification<T> matching(Boolean active, String search) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (active != null) {
				predicates.add(builder.equal(root.get("active"), active));
			}
			if (StringUtils.hasText(search)) {
				String pattern = "%" + escapeLike(search.strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("name")), pattern, '\\'),
						builder.like(builder.lower(root.get("code")), pattern, '\\')));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	static void requireSortable(Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
	}

	/** Whether a failed save was caused by the named unique constraint. */
	static boolean violates(DataIntegrityViolationException ex, String constraintName) {
		return ex.getCause() instanceof ConstraintViolationException violation
				&& constraintName.equalsIgnoreCase(violation.getConstraintName());
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

}
