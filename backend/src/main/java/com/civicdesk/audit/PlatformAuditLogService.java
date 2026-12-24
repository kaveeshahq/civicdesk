package com.civicdesk.audit;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.civicdesk.identity.UserAccounts;
import com.civicdesk.identity.UserRef;
import com.civicdesk.shared.audit.PlatformAuditAction;
import com.civicdesk.shared.audit.PlatformAuditEntry;
import com.civicdesk.shared.audit.PlatformAuditTrail;
import com.civicdesk.shared.error.InvalidRequestException;
import jakarta.persistence.criteria.Predicate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The platform's own audit log: signing in and out, and what Platform Administrators do.
 * Nothing of any institution's records is in it.
 */
@Service
class PlatformAuditLogService implements PlatformAuditTrail {

	static final String SORT_FIELD = "occurredAt";

	private final PlatformAuditEventRepository events;

	private final UserAccounts accounts;

	private final ZoneId timeZone;

	PlatformAuditLogService(PlatformAuditEventRepository events, UserAccounts accounts,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.events = events;
		this.accounts = accounts;
		this.timeZone = ZoneId.of(timeZone);
	}

	@Override
	@Transactional
	public void record(PlatformAuditEntry entry) {
		AuditLogService.requireWritable();
		this.events.save(PlatformAuditEvent.of(entry, AuditLogService.now()));
	}

	/**
	 * @param action only lines of this kind, or {@code null}
	 * @param subjectId only lines about this account or institution, or {@code null}
	 * @param reference only lines about the account with this email or the institution with
	 * this code, ignoring case, or {@code null}
	 */
	@Transactional(readOnly = true)
	Page<PlatformAuditLine> search(AuditPeriod period, PlatformAuditAction action, UUID subjectId, String reference,
			Pageable pageable) {
		Sort.Direction direction = Sort.Direction.DESC;
		for (Sort.Order order : pageable.getSort()) {
			if (!SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. The audit log is sorted by " + SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
				Sort.by(direction, SORT_FIELD, "id"));
		Page<PlatformAuditEvent> page = this.events.findAll(matching(period, action, subjectId, reference), sorted);
		List<PlatformAuditLine> lines = describe(page.getContent());
		return page.map((event) -> lines.get(page.getContent().indexOf(event)));
	}

	private Specification<PlatformAuditEvent> matching(AuditPeriod period, PlatformAuditAction action, UUID subjectId,
			String reference) {
		Instant start = period.start(this.timeZone);
		Instant end = period.end(this.timeZone);
		String quoted = (reference == null || reference.isBlank()) ? null
				: reference.strip().toLowerCase(Locale.ROOT);
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (start != null) {
				predicates.add(builder.greaterThanOrEqualTo(root.get("occurredAt"), start));
			}
			if (end != null) {
				predicates.add(builder.lessThan(root.get("occurredAt"), end));
			}
			if (action != null) {
				predicates.add(builder.equal(root.get("action"), action));
			}
			if (subjectId != null) {
				predicates.add(builder.equal(root.get("subjectId"), subjectId));
			}
			if (quoted != null) {
				predicates.add(builder.equal(builder.lower(root.get("subjectReference")), quoted));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	private List<PlatformAuditLine> describe(List<PlatformAuditEvent> found) {
		Map<UUID, UserRef> people = this.accounts
			.findByIds(found.stream().map(PlatformAuditEvent::getActor).filter(Objects::nonNull).distinct().toList());
		return found.stream()
			.map((event) -> new PlatformAuditLine(event.getId(), event.getOccurredAt(),
					Account.of(people.get(event.getActor())), event.getAction(),
					(event.getSubjectId() != null) ? new Subject(event.getSubjectType(), event.getSubjectId(),
							event.getSubjectReference()) : null,
					event.getSummary(), event.getIpAddress()))
			.toList();
	}

	/**
	 * A line of the platform's audit log as it is shown.
	 *
	 * @param actor whoever did it; absent when nobody was signed in, as with a sign-in that
	 * failed
	 * @param subject the account or institution it is about; absent for a sign-in that named
	 * an address no account has
	 * @param ipAddress where the request came from; given for signing in and out only
	 */
	record PlatformAuditLine(UUID id, Instant occurredAt, Account actor, PlatformAuditAction action, Subject subject,
			String summary, String ipAddress) {
	}

	record Account(UUID id, String email, String displayName) {

		static Account of(UserRef user) {
			return (user != null) ? new Account(user.id(), user.email(), user.displayName()) : null;
		}

	}

	/** @param reference the account's email or the institution's code */
	record Subject(PlatformAuditEntry.SubjectType type, UUID id, String reference) {
	}

}
