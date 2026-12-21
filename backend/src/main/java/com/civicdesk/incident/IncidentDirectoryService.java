package com.civicdesk.incident;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Answers what other modules ask about incidents. */
@Service
class IncidentDirectoryService implements IncidentDirectory {

	private final IncidentRepository incidents;

	private final IncidentLocationRepository affected;

	IncidentDirectoryService(IncidentRepository incidents, IncidentLocationRepository affected) {
		this.incidents = incidents;
		this.affected = affected;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<IncidentRef> find(UUID incidentId) {
		return this.incidents.findById(incidentId).map(IncidentDirectoryService::toRef);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, IncidentRef> findByIds(Collection<UUID> incidentIds) {
		if (incidentIds.isEmpty()) {
			return Map.of();
		}
		return this.incidents.findAllById(incidentIds)
			.stream()
			.map(IncidentDirectoryService::toRef)
			.collect(Collectors.toMap(IncidentRef::id, Function.identity()));
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, List<IncidentRef>> findByAffectedLocationSince(Instant since) {
		List<Incident> found = this.incidents
			.findByStartedAtGreaterThanEqualAndStatusNotOrderByStartedAtAscIdAsc(since, IncidentStatus.WITHDRAWN);
		if (found.isEmpty()) {
			return Map.of();
		}
		Map<UUID, List<UUID>> locationsOf = this.affected
			.findByIncidentIdInAndRemovedAtIsNull(found.stream().map(Incident::getId).toList())
			.stream()
			.collect(Collectors.groupingBy(IncidentLocation::getIncidentId,
					Collectors.mapping(IncidentLocation::getLocationId, Collectors.toList())));
		Map<UUID, List<IncidentRef>> byLocation = new LinkedHashMap<>();
		for (Incident incident : found) {
			for (UUID locationId : locationsOf.getOrDefault(incident.getId(), List.of())) {
				byLocation.computeIfAbsent(locationId, (id) -> new ArrayList<>()).add(toRef(incident));
			}
		}
		return byLocation;
	}

	private static IncidentRef toRef(Incident incident) {
		return new IncidentRef(incident.getId(), incident.getIncidentNumber(), incident.getTitle(),
				incident.getStatus().name(), incident.getCategory().name(), incident.getStartedAt());
	}

}
