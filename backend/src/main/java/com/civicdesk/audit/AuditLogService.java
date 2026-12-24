package com.civicdesk.audit;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;
import com.civicdesk.shared.csv.CsvTable;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.Predicate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The audit log of the current institution: written to by every module, read by those who
 * answer for the institution.
 */
@Service
class AuditLogService implements AuditTrail {

	static final String SORT_FIELD = "occurredAt";

	/** More lines than this are not put into one file; the question has to be narrowed. */
	static final int DOWNLOAD_LIMIT = 10_000;

	private final AuditEventRepository events;

	private final MemberDirectory members;

	private final ZoneId timeZone;

	AuditLogService(AuditEventRepository events, MemberDirectory members,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.events = events;
		this.members = members;
		this.timeZone = ZoneId.of(timeZone);
	}

	@Override
	@Transactional
	public void record(AuditEntry entry) {
		requireWritable();
		this.events.save(AuditEvent.of(entry, now()));
	}

	/**
	 * A transaction that only reads would drop the line without a word. Whoever calls from one
	 * has to hear of it, not find the log empty later.
	 */
	static void requireWritable() {
		if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
			throw new IllegalStateException("An audit line cannot be written inside a read-only transaction");
		}
	}

	@Transactional(readOnly = true)
	Page<AuditLine> search(Filter filter, Pageable pageable) {
		Sort.Direction direction = Sort.Direction.DESC;
		for (Sort.Order order : pageable.getSort()) {
			if (!SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. The audit log is sorted by " + SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Lines written at the same instant keep the order they were written in.
		Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
				Sort.by(direction, SORT_FIELD, "id"));
		Page<AuditEvent> page = this.events.findAll(matching(filter), sorted);
		List<AuditLine> lines = describe(page.getContent());
		return page.map((event) -> lines.get(page.getContent().indexOf(event)));
	}

	/**
	 * What a search finds, as a file, newest first. Taking the log out of the application is
	 * itself written to the log.
	 * @throws InvalidRequestException if more lines match than one file is given
	 */
	@Transactional
	CsvTable download(Filter filter, InstitutionAccess access) {
		Page<AuditEvent> page = this.events.findAll(matching(filter),
				PageRequest.of(0, DOWNLOAD_LIMIT, Sort.by(Sort.Direction.DESC, SORT_FIELD, "id")));
		if (page.getTotalElements() > DOWNLOAD_LIMIT) {
			throw new InvalidRequestException("audit.download-too-large",
					page.getTotalElements() + " lines match, and one file holds " + DOWNLOAD_LIMIT
							+ " at most. Narrow the period, or ask for one person or one kind of record.");
		}
		CsvTable table = new CsvTable("When", "Who", "Area", "Action", "Record", "What happened");
		for (AuditLine line : describe(page.getContent())) {
			table.row(line.occurredAt().atZone(this.timeZone).toLocalDateTime().truncatedTo(ChronoUnit.SECONDS),
					(line.actor() != null) ? line.actor().displayName() : "Platform administration",
					line.areaLabel(), AuditEntry.words(line.action()),
					(line.subject() != null) ? line.subject().reference() : null, line.summary());
		}
		long lines = page.getTotalElements();
		record(AuditEntry.of(AuditArea.AUDIT, "LOG_DOWNLOADED", null, null,
				lines + ((lines == 1) ? " line, " : " lines, ") + filter.words(this.members), access.membershipId()));
		return table;
	}

	private Specification<AuditEvent> matching(Filter filter) {
		Instant start = filter.period().start(this.timeZone);
		Instant end = filter.period().end(this.timeZone);
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (start != null) {
				predicates.add(builder.greaterThanOrEqualTo(root.get("occurredAt"), start));
			}
			if (end != null) {
				predicates.add(builder.lessThan(root.get("occurredAt"), end));
			}
			if (filter.actor() != null) {
				predicates.add(builder.equal(root.get("actor"), filter.actor()));
			}
			if (filter.area() != null) {
				predicates.add(builder.equal(root.get("area"), filter.area()));
			}
			if (filter.action() != null) {
				predicates.add(builder.equal(root.get("action"), filter.action()));
			}
			if (filter.subjectId() != null) {
				predicates.add(builder.equal(root.get("subjectId"), filter.subjectId()));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	private List<AuditLine> describe(List<AuditEvent> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(AuditEvent::getActor).filter(Objects::nonNull).distinct().toList());
		return found.stream()
			.map((event) -> new AuditLine(event.getId(), event.getOccurredAt(), Person.of(people.get(event.getActor())),
					event.getArea(), event.getArea().label(), event.getAction(),
					(event.getSubjectId() != null || event.getSubjectReference() != null)
							? new Subject(event.getSubjectId(), event.getSubjectReference()) : null,
					event.getSummary()))
			.toList();
	}

	static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	/**
	 * What a search is narrowed to. Whatever is {@code null} is not asked about.
	 *
	 * @param actor the membership of whoever did it
	 * @param action as it stands in the log: {@code STATUS_CHANGED}
	 * @param subjectId the record it was done to
	 */
	record Filter(AuditPeriod period, UUID actor, AuditArea area, String action, UUID subjectId) {

		Filter {
			action = (action == null || action.isBlank()) ? null : action.strip();
		}

		/** The search in words, for the line that says the log was downloaded. */
		String words(MemberDirectory members) {
			StringBuilder words = new StringBuilder(this.period.words());
			if (this.actor != null) {
				words.append(", by ")
					.append(members.find(this.actor).map(MemberRef::displayName).orElse("an unknown member"));
			}
			if (this.area != null) {
				words.append(", ").append(this.area.label().toLowerCase(Locale.ROOT));
			}
			if (this.action != null) {
				words.append(", ").append(AuditEntry.words(this.action).toLowerCase(Locale.ROOT));
			}
			if (this.subjectId != null) {
				words.append(", one record");
			}
			return words.toString();
		}

	}

	/**
	 * A line of the audit log as it is shown.
	 *
	 * @param actor whoever did it; absent when it was done by the platform's administration
	 * @param action what was done, as the area names it
	 * @param subject the record it was done to; absent where there is none
	 */
	record AuditLine(UUID id, Instant occurredAt, Person actor, AuditArea area, String areaLabel, String action,
			Subject subject, String summary) {
	}

	/** A member, as named in the log. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/** @param reference the record as people quote it, such as a case number or a member's email */
	record Subject(UUID id, String reference) {
	}

}
