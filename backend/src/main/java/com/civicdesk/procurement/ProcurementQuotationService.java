package com.civicdesk.procurement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.procurement.ProcurementQuotationFileRepository.FileCount;
import com.civicdesk.procurement.ProcurementService.Person;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for the quotations of the procurement requests of the current institution: adding
 * what suppliers offered, correcting it, withdrawing what was added by mistake, and marking
 * one quotation as the one to go with.
 *
 * <p>Quotations can be worked on while the request is a draft and after it is handed in, but
 * not once it is cancelled. Whoever may work on the request may work on its quotations;
 * whoever may see the request may see them.
 */
@Service
class ProcurementQuotationService {

	private final ProcurementService requests;

	private final ProcurementQuotationRepository quotations;

	private final ProcurementQuotationFileRepository files;

	private final MemberDirectory members;

	ProcurementQuotationService(ProcurementService requests, ProcurementQuotationRepository quotations,
			ProcurementQuotationFileRepository files, MemberDirectory members) {
		this.requests = requests;
		this.quotations = quotations;
		this.files = files;
		this.members = members;
	}

	/** Adds what a supplier offered to a request, and notes it in the request's timeline. */
	@Transactional
	QuotationView add(UUID requestId, QuotationDetails details, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadToWorkOn(requestId, access);
		request.requireQuotationsOpen();
		if (this.quotations.countByRequestIdAndWithdrawnAtIsNull(request.getId()) >= ProcurementQuotation.MAX_PER_REQUEST) {
			throw new ConflictException("procurement.too-many-quotations",
					"A request can have at most " + ProcurementQuotation.MAX_PER_REQUEST
							+ " quotations. Withdraw one that is not needed before adding another.");
		}
		ProcurementQuotation quotation = this.quotations.saveAndFlush(
				ProcurementQuotation.add(request.getId(), details, access.membershipId(), this.requests.today()));
		this.requests.note(request, ProcurementActivityType.QUOTATION_ADDED, access, quotation.described());
		return describe(request, quotation);
	}

	/** Every quotation the request ever had, withdrawn ones included, in the order they were added. */
	@Transactional(readOnly = true)
	List<QuotationView> list(UUID requestId, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadVisible(requestId, access);
		return describe(this.quotations.findByRequestIdOrderByCreatedAtAscIdAsc(request.getId()));
	}

	/**
	 * Corrects what a quotation says, and writes what changed into the request's timeline.
	 * Sending the same again changes nothing and records nothing.
	 * @param expectedVersion the version of the quotation the caller last read
	 */
	@Transactional
	QuotationView change(UUID requestId, UUID quotationId, long expectedVersion, QuotationDetails details,
			InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadToWorkOn(requestId, access);
		request.requireQuotationsOpen();
		ProcurementQuotation quotation = load(request, quotationId);
		if (quotation.getVersion() != expectedVersion) {
			throw new ConflictException("procurement.quotation-stale-version",
					"The quotation was changed after you loaded it. Reload it and apply your changes again.");
		}
		String supplierBefore = quotation.getSupplier();
		List<String> changes = quotation.change(details, this.requests.today());
		if (changes.isEmpty()) {
			return describe(request, quotation);
		}
		this.quotations.saveAndFlush(quotation);
		this.requests.note(request, ProcurementActivityType.QUOTATION_CHANGED, access,
				supplierBefore + ". " + String.join("; ", changes));
		return describe(request, quotation);
	}

	/**
	 * Marks a quotation as added by mistake. It stays listed with the reason and no longer
	 * counts. If it was the one the request recommended, the request recommends none.
	 */
	@Transactional
	QuotationView withdraw(UUID requestId, UUID quotationId, String reason, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadToWorkOn(requestId, access);
		request.requireQuotationsOpen();
		ProcurementQuotation quotation = load(request, quotationId);
		boolean wasRecommended = quotation.isRecommended();
		quotation.withdraw(reason, access.membershipId(), ProcurementService.now());
		this.quotations.saveAndFlush(quotation);
		this.requests.note(request, ProcurementActivityType.QUOTATION_WITHDRAWN, access, quotation.described() + ". "
				+ quotation.getWithdrawnReason() + (wasRecommended ? " It was the recommended quotation." : ""));
		return describe(request, quotation);
	}

	/**
	 * Marks a quotation as the one to go with, in place of whichever was. A quotation that is
	 * not the cheapest needs a reason. Recommending the same again with the same reason changes
	 * nothing and records nothing.
	 */
	@Transactional
	QuotationView recommend(UUID requestId, UUID quotationId, String reason, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadToWorkOn(requestId, access);
		request.requireQuotationsOpen();
		ProcurementQuotation quotation = load(request, quotationId);
		quotation.requireNotWithdrawn();
		List<ProcurementQuotation> current = this.quotations.findByRequestIdAndWithdrawnAtIsNull(request.getId());
		boolean cheapest = ProcurementService.isCheapest(quotation, current);
		if (!cheapest && ProcurementRequest.tidy(reason) == null) {
			throw new InvalidRequestException("procurement.recommendation-reason-required",
					"The quotation from " + quotation.getSupplier()
							+ " is not the cheapest. Say why it is the one to go with.");
		}
		Optional<ProcurementQuotation> previous = current.stream()
			.filter((other) -> other.isRecommended() && !other.getId().equals(quotation.getId()))
			.findFirst();
		if (previous.isPresent()) {
			// Written first, on its own: the database allows one recommended quotation per request.
			previous.get().stopRecommending();
			this.quotations.saveAndFlush(previous.get());
		}
		if (quotation.recommend(reason)) {
			this.quotations.saveAndFlush(quotation);
			this.requests.note(request, ProcurementActivityType.QUOTATION_RECOMMENDED, access,
					quotation.described() + (cheapest ? " (the cheapest)" : "")
							+ ((quotation.getRecommendedReason() != null) ? ". " + quotation.getRecommendedReason() : ""));
		}
		return describe(request, quotation);
	}

	/** Takes back the mark as the one to go with, so the request recommends no quotation. */
	@Transactional
	QuotationView stopRecommending(UUID requestId, UUID quotationId, InstitutionAccess access) {
		ProcurementRequest request = this.requests.loadToWorkOn(requestId, access);
		request.requireQuotationsOpen();
		ProcurementQuotation quotation = load(request, quotationId);
		if (!quotation.isRecommended()) {
			throw new NotFoundException("procurement.quotation-not-recommended",
					"The quotation from " + quotation.getSupplier() + " is not the recommended one.");
		}
		quotation.stopRecommending();
		this.quotations.saveAndFlush(quotation);
		this.requests.note(request, ProcurementActivityType.RECOMMENDATION_REMOVED, access, quotation.described());
		return describe(request, quotation);
	}

	/** The quotation of the given request. One of another request is reported as not existing. */
	ProcurementQuotation load(ProcurementRequest request, UUID quotationId) {
		return this.quotations.findByIdAndRequestId(quotationId, request.getId())
			.orElseThrow(() -> new NotFoundException("procurement.quotation-not-found",
					request.getRequestNumber() + " has no quotation with the id " + quotationId + "."));
	}

	private QuotationView describe(ProcurementRequest request, ProcurementQuotation quotation) {
		return describe(this.quotations.findByRequestIdOrderByCreatedAtAscIdAsc(request.getId())).stream()
			.filter((view) -> view.id().equals(quotation.getId()))
			.findFirst()
			.orElseThrow();
	}

	/**
	 * Gathers what is needed to show the quotations of one request: the people's names, how
	 * many files each has, and which is the cheapest.
	 */
	private List<QuotationView> describe(List<ProcurementQuotation> found) {
		if (found.isEmpty()) {
			return List.of();
		}
		Map<UUID, MemberRef> people = this.members.findByIds(found.stream()
			.flatMap((quotation) -> Stream.of(quotation.getAddedBy(), quotation.getWithdrawnBy()))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		Map<UUID, Long> fileCounts = this.files
			.countCurrentByQuotationIds(found.stream().map(ProcurementQuotation::getId).toList())
			.stream()
			.collect(Collectors.toMap(FileCount::getQuotationId, FileCount::getFiles));
		List<ProcurementQuotation> current = found.stream().filter((quotation) -> !quotation.isWithdrawn()).toList();
		LocalDate today = this.requests.today();
		return found.stream()
			.map((quotation) -> new QuotationView(quotation.getId(), quotation.getSupplier(),
					quotation.getSupplierReference(), quotation.getQuotedOn(), quotation.getAmount(),
					quotation.getValidUntil(), quotation.isExpired(today), quotation.getNote(),
					!quotation.isWithdrawn() && ProcurementService.isCheapest(quotation, current),
					quotation.isRecommended(), quotation.getRecommendedReason(),
					fileCounts.getOrDefault(quotation.getId(), 0L), Person.of(people.get(quotation.getAddedBy())),
					quotation.isWithdrawn(), quotation.getWithdrawnReason(),
					(quotation.getWithdrawnBy() != null) ? Person.of(people.get(quotation.getWithdrawnBy())) : null,
					quotation.getWithdrawnAt(), quotation.getVersion(), quotation.getCreatedAt()))
			.toList();
	}

	/**
	 * A quotation as shown to those who may see its request.
	 *
	 * @param supplierReference the number the supplier put on it, if any
	 * @param amount the whole offer, in rupees
	 * @param expired whether the day the offer stood until has passed
	 * @param cheapest whether no other quotation of the request is cheaper; never for a
	 * withdrawn one
	 * @param recommended whether it is the one to go with
	 * @param fileCount how many scanned copies it has, not counting withdrawn ones
	 * @param withdrawn whether it was marked as added by mistake; if so it no longer counts
	 */
	record QuotationView(UUID id, String supplier, String supplierReference, LocalDate quotedOn, BigDecimal amount,
			LocalDate validUntil, boolean expired, String note, boolean cheapest, boolean recommended,
			String recommendationReason, long fileCount, Person addedBy, boolean withdrawn, String withdrawnReason,
			Person withdrawnBy, Instant withdrawnAt, long version, Instant createdAt) {
	}

}
