package com.civicdesk.institution;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.shared.audit.PlatformAuditAction;
import com.civicdesk.shared.audit.PlatformAuditEntry;
import com.civicdesk.shared.audit.PlatformAuditTrail;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import jakarta.persistence.criteria.Predicate;
import org.hibernate.exception.ConstraintViolationException;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * Use cases for managing institutions. Each public method is one transaction: either the
 * whole change is saved, including its history entry, or none of it is.
 */
@Service
class InstitutionService implements InstitutionDirectory {

	static final Set<String> SORTABLE_FIELDS = Set.of("code", "name", "status", "createdAt", "updatedAt");

	private static final String UNIQUE_CODE_CONSTRAINT = "uq_institution_code";

	private final InstitutionRepository institutions;

	private final InstitutionStatusChangeRepository statusChanges;

	private final ObjectProvider<ActivationPrecondition> activationPreconditions;

	private final TransactionTemplate transactionTemplate;

	private final PlatformAuditTrail audit;

	private final AuditorAware<UUID> signedIn;

	InstitutionService(InstitutionRepository institutions, InstitutionStatusChangeRepository statusChanges,
			ObjectProvider<ActivationPrecondition> activationPreconditions, TransactionTemplate transactionTemplate,
			PlatformAuditTrail audit, AuditorAware<UUID> signedIn) {
		this.institutions = institutions;
		this.statusChanges = statusChanges;
		this.activationPreconditions = activationPreconditions;
		this.transactionTemplate = transactionTemplate;
		this.audit = audit;
		this.signedIn = signedIn;
	}

	@Transactional
	Institution create(String code, InstitutionDetails details) {
		if (this.institutions.existsByCode(code)) {
			throw duplicateCode(code);
		}
		Institution created = saveCatchingDuplicateCode(Institution.create(code, details));
		record(PlatformAuditAction.INSTITUTION_CREATED, created, "Created " + named(created));
		return created;
	}

	@Transactional(readOnly = true)
	Institution get(UUID id) {
		return load(id);
	}

	/**
	 * @param status only institutions in this status, or {@code null} for any
	 * @param search only institutions whose name or code contains this text, ignoring case
	 */
	@Transactional(readOnly = true)
	Page<Institution> search(InstitutionStatus status, String search, Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		return this.institutions.findAll(matching(status, search), pageable);
	}

	/**
	 * @param expectedVersion the version the caller last read; a mismatch means someone else
	 * changed the institution in the meantime, and the update is refused instead of
	 * overwriting their change
	 */
	@Transactional
	Institution update(UUID id, long expectedVersion, String code, InstitutionDetails details) {
		Institution institution = load(id);
		if (institution.getVersion() != expectedVersion) {
			throw new ConflictException("institution.stale-version",
					"The institution was changed after you loaded it. Reload it and apply your changes again.");
		}
		// Look the code up before touching the institution. A query run after a change would
		// make Hibernate save the half-finished change first, producing two saves for one edit.
		if (!institution.getCode().equals(code) && this.institutions.existsByCode(code)) {
			throw duplicateCode(code);
		}
		String before = named(institution);
		institution.updateDetails(details);
		institution.changeCode(code);
		Institution saved = saveCatchingDuplicateCode(institution);
		String now = named(saved);
		record(PlatformAuditAction.INSTITUTION_CHANGED, saved,
				"Changed the details of " + now + (now.equals(before) ? "" : ", until now " + before));
		return saved;
	}

	/**
	 * Not one transaction like the other methods: the preconditions are checked first, each
	 * doing its own database work, and only the status change itself is transactional.
	 */
	Institution activate(UUID id) {
		requireStatus(load(id), InstitutionStatus.PENDING);
		this.activationPreconditions.orderedStream()
			.map((precondition) -> precondition.reasonActivationIsBlocked(id))
			.flatMap(Optional::stream)
			.findFirst()
			.ifPresent((reason) -> {
				throw new ConflictException("institution.activation-blocked", reason);
			});
		return this.transactionTemplate
			.execute((status) -> changeStatus(id, InstitutionStatus.ACTIVE, InstitutionStatus.PENDING, null));
	}

	@Transactional
	Institution suspend(UUID id, String reason) {
		return changeStatus(id, InstitutionStatus.SUSPENDED, InstitutionStatus.ACTIVE, reason);
	}

	@Transactional
	Institution reinstate(UUID id) {
		return changeStatus(id, InstitutionStatus.ACTIVE, InstitutionStatus.SUSPENDED, null);
	}

	@Transactional
	Institution deactivate(UUID id, String reason) {
		return changeStatus(id, InstitutionStatus.DEACTIVATED, null, reason);
	}

	@Transactional(readOnly = true)
	List<InstitutionStatusChange> statusHistory(UUID id) {
		load(id);
		return this.statusChanges.findByInstitutionIdOrderByChangedAtAsc(id);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<InstitutionRef> findById(UUID institutionId) {
		return this.institutions.findById(institutionId).map(InstitutionService::toRef);
	}

	@Override
	@Transactional(readOnly = true)
	public InstitutionRef requireActive(UUID institutionId) {
		Institution institution = load(institutionId);
		if (institution.getStatus() != InstitutionStatus.ACTIVE) {
			throw new ConflictException("institution.not-active",
					"The institution is " + institution.getStatus() + " and cannot be used.");
		}
		return toRef(institution);
	}

	@Override
	@Transactional(readOnly = true)
	public List<InstitutionRef> findActive() {
		return this.institutions.findByStatusOrderByCode(InstitutionStatus.ACTIVE)
			.stream()
			.map(InstitutionService::toRef)
			.toList();
	}

	/**
	 * @param requiredCurrent the status the institution must be in for this action, or
	 * {@code null} when the action is allowed from more than one status. "Activate" and
	 * "reinstate" both lead to ACTIVE but are different actions, so each names where it starts.
	 */
	private Institution changeStatus(UUID id, InstitutionStatus target, InstitutionStatus requiredCurrent,
			String reason) {
		Institution institution = load(id);
		if (requiredCurrent != null) {
			requireStatus(institution, requiredCurrent);
		}
		InstitutionStatus previous = institution.transitionTo(target);
		this.statusChanges.save(InstitutionStatusChange.of(institution.getId(), previous, target, reason));
		// Flushing here means the returned institution already carries its new version.
		Institution saved = this.institutions.saveAndFlush(institution);
		PlatformAuditAction action = switch (target) {
			case ACTIVE -> (previous == InstitutionStatus.SUSPENDED) ? PlatformAuditAction.INSTITUTION_REINSTATED
					: PlatformAuditAction.INSTITUTION_ACTIVATED;
			case SUSPENDED -> PlatformAuditAction.INSTITUTION_SUSPENDED;
			case DEACTIVATED -> PlatformAuditAction.INSTITUTION_DEACTIVATED;
			case PENDING -> throw new IllegalStateException("No institution goes back to PENDING");
		};
		String verb = switch (action) {
			case INSTITUTION_REINSTATED -> "Reinstated ";
			case INSTITUTION_SUSPENDED -> "Suspended ";
			case INSTITUTION_DEACTIVATED -> "Deactivated ";
			default -> "Activated ";
		};
		String why = (reason != null && !reason.isBlank()) ? ": " + reason.strip() : "";
		record(action, saved, verb + named(saved) + why);
		return saved;
	}

	/** Writes what a Platform Administrator did to an institution into the platform's audit log. */
	private void record(PlatformAuditAction action, Institution institution, String summary) {
		this.audit.record(PlatformAuditEntry.institution(action, this.signedIn.getCurrentAuditor().orElse(null),
				institution.getId(), institution.getCode(), summary));
	}

	private static String named(Institution institution) {
		return institution.getName() + " (" + institution.getCode() + ")";
	}

	private static void requireStatus(Institution institution, InstitutionStatus required) {
		if (institution.getStatus() != required) {
			throw new ConflictException("institution.invalid-status-transition", "This action applies to an institution"
					+ " that is " + required + ", but this one is " + institution.getStatus() + ".");
		}
	}

	private Institution load(UUID id) {
		return this.institutions.findById(id)
			.orElseThrow(() -> new NotFoundException("institution.not-found", "No institution has the id " + id + "."));
	}

	/**
	 * Two requests can pass the "does this code exist" check at the same moment. The database's
	 * unique constraint settles it; this turns the loser's failure into the same answer the
	 * check would have given.
	 */
	private Institution saveCatchingDuplicateCode(Institution institution) {
		try {
			return this.institutions.saveAndFlush(institution);
		}
		catch (DataIntegrityViolationException ex) {
			if (ex.getCause() instanceof ConstraintViolationException violation
					&& UNIQUE_CODE_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName())) {
				throw duplicateCode(institution.getCode());
			}
			throw ex;
		}
	}

	private static ConflictException duplicateCode(String code) {
		return new ConflictException("institution.code-already-exists",
				"An institution with the code " + code + " already exists.");
	}

	private static InstitutionRef toRef(Institution institution) {
		return new InstitutionRef(institution.getId(), institution.getCode(), institution.getName(),
				institution.getStatus());
	}

	private static Specification<Institution> matching(InstitutionStatus status, String search) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (status != null) {
				predicates.add(builder.equal(root.get("status"), status));
			}
			if (StringUtils.hasText(search)) {
				String pattern = "%" + escapeLike(search.strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("name")), pattern, '\\'),
						builder.like(builder.lower(root.get("code")), pattern, '\\')));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

}
