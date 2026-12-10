package com.civicdesk.organization;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class OrganizationDirectoryService implements OrganizationDirectory {

	private final DepartmentRepository departments;

	private final LocationRepository locations;

	OrganizationDirectoryService(DepartmentRepository departments, LocationRepository locations) {
		this.departments = departments;
		this.locations = locations;
	}

	@Override
	public Optional<UnitRef> findDepartment(UUID departmentId) {
		return this.departments.findById(departmentId).map(OrganizationDirectoryService::toRef);
	}

	@Override
	public Optional<UnitRef> findLocation(UUID locationId) {
		return this.locations.findById(locationId).map(OrganizationDirectoryService::toRef);
	}

	@Override
	public Map<UUID, UnitRef> findDepartments(Collection<UUID> departmentIds) {
		return this.departments.findAllById(departmentIds)
			.stream()
			.map(OrganizationDirectoryService::toRef)
			.collect(Collectors.toMap(UnitRef::id, Function.identity()));
	}

	@Override
	public Map<UUID, UnitRef> findLocations(Collection<UUID> locationIds) {
		return this.locations.findAllById(locationIds)
			.stream()
			.map(OrganizationDirectoryService::toRef)
			.collect(Collectors.toMap(UnitRef::id, Function.identity()));
	}

	private static UnitRef toRef(OrganizationalUnit unit) {
		return new UnitRef(unit.getId(), unit.getCode(), unit.getName(), unit.isActive());
	}

}
