package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Answers other modules' questions about cases, and takes their additions to a timeline. */
@Service
class CaseDirectoryService implements CaseDirectory, CaseTimeline {

	private final ServiceCaseRepository cases;

	private final CaseActivityRepository activities;

	private final CaseService caseService;

	CaseDirectoryService(ServiceCaseRepository cases, CaseActivityRepository activities, CaseService caseService) {
		this.cases = cases;
		this.activities = activities;
		this.caseService = caseService;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<CaseRef> findVisibleTo(UUID caseId, InstitutionAccess access) {
		return this.cases.findById(caseId)
			.filter((serviceCase) -> CaseVisibility.canSee(access, serviceCase))
			.map(CaseDirectoryService::toRef);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, CaseRef> findByIds(Collection<UUID> caseIds) {
		if (caseIds.isEmpty()) {
			return Map.of();
		}
		return this.cases.findAllById(caseIds)
			.stream()
			.map(CaseDirectoryService::toRef)
			.collect(Collectors.toMap(CaseRef::id, Function.identity()));
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<CaseEquipment> findEquipment(UUID caseId) {
		return this.cases.findById(caseId)
			.filter((serviceCase) -> serviceCase.getEquipmentDescription() != null)
			.map((serviceCase) -> new CaseEquipment(serviceCase.getEquipmentDescription(),
					serviceCase.getEquipmentIdentifier(), serviceCase.getAssetId()));
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<UUID> findAssignee(UUID caseId) {
		return this.cases.findById(caseId).map(ServiceCase::getAssignedTo);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, List<CaseRef>> findNamingAssetsSince(Instant since) {
		return this.cases
			.findByAssetIdIsNotNullAndCreatedAtGreaterThanEqualAndStatusNotOrderByCreatedAtAscIdAsc(since,
					CaseStatus.CANCELLED)
			.stream()
			.collect(Collectors.groupingBy(ServiceCase::getAssetId, LinkedHashMap::new,
					Collectors.mapping(CaseDirectoryService::toRef, Collectors.toList())));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordLetter(UUID caseId, CaseLetterEvent event, UUID actor, String description) {
		this.activities.save(CaseActivity.letter(caseId, event.activityType(), actor, description));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordTransfer(UUID caseId, CaseTransferEvent event, InstitutionAccess access, String description) {
		this.activities
			.save(CaseActivity.transfer(caseId, event.activityType(), access.membershipId(), description));
		if (event.stageThatFollows() != null) {
			this.caseService.followEquipment(caseId, event.stageThatFollows(), "Followed the transfer. " + description,
					access);
		}
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordIncident(UUID caseId, CaseIncidentEvent event, UUID actor, String description) {
		this.activities.save(CaseActivity.incident(caseId, event.activityType(), actor, description));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordProcurement(UUID caseId, CaseProcurementEvent event, UUID actor, String description) {
		this.activities.save(CaseActivity.procurement(caseId, event.activityType(), actor, description));
	}

	private static CaseRef toRef(ServiceCase serviceCase) {
		return new CaseRef(serviceCase.getId(), serviceCase.getCaseNumber(), serviceCase.getTitle(),
				serviceCase.getStatus().name());
	}

}
