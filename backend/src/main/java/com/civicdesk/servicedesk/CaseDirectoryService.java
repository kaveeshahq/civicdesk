package com.civicdesk.servicedesk;

import java.util.Collection;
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

	CaseDirectoryService(ServiceCaseRepository cases, CaseActivityRepository activities) {
		this.cases = cases;
		this.activities = activities;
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
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordLetter(UUID caseId, CaseLetterEvent event, UUID actor, String description) {
		this.activities.save(CaseActivity.letter(caseId, event.activityType(), actor, description));
	}

	private static CaseRef toRef(ServiceCase serviceCase) {
		return new CaseRef(serviceCase.getId(), serviceCase.getCaseNumber(), serviceCase.getTitle(),
				serviceCase.getStatus().name());
	}

}
