package com.civicdesk.organization;

import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.NotFoundException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases for an institution's locations. Every method works on the current institution
 * only; a location of another institution simply does not exist as far as this class can
 * tell.
 */
@Service
class LocationService {

	private static final String UNIQUE_CODE_CONSTRAINT = "uq_location_code";

	private final LocationRepository locations;

	private final StructureAudit audit;

	LocationService(LocationRepository locations, StructureAudit audit) {
		this.locations = locations;
		this.audit = audit;
	}

	@Transactional
	Location create(LocationDetails details, UUID actor) {
		if (this.locations.existsByCode(details.code())) {
			throw duplicateCode(details.code());
		}
		Location created = save(Location.create(details.code(), details.name(), details.nameSi(), details.nameTa(),
				details.type(), details.address(), details.district(), details.contactPhone()));
		this.audit.created(created, actor);
		return created;
	}

	@Transactional(readOnly = true)
	Location get(UUID id) {
		return load(id);
	}

	@Transactional(readOnly = true)
	Page<Location> search(Boolean active, String search, Pageable pageable) {
		UnitSupport.requireSortable(pageable);
		return this.locations.findAll(UnitSupport.matching(active, search), pageable);
	}

	/**
	 * @param expectedVersion the version the caller last read; the update is refused if the
	 * location has been changed since
	 * @param actor the membership of whoever is making the change
	 */
	@Transactional
	Location update(UUID id, long expectedVersion, LocationDetails details, UUID actor) {
		Location location = load(id);
		if (location.getVersion() != expectedVersion) {
			throw new ConflictException("location.stale-version",
					"The location was changed after you loaded it. Reload it and apply your changes again.");
		}
		// Checked before the location is touched, so the lookup does not trigger a save of
		// the half-finished change.
		if (!location.getCode().equals(details.code()) && this.locations.existsByCode(details.code())) {
			throw duplicateCode(details.code());
		}
		String before = StructureAudit.named(location);
		location.update(details.code(), details.name(), details.nameSi(), details.nameTa(), details.type(),
				details.address(), details.district(), details.contactPhone());
		Location saved = save(location);
		this.audit.changed(saved, before, actor);
		return saved;
	}

	@Transactional
	Location deactivate(UUID id, UUID actor) {
		Location location = load(id);
		location.deactivate();
		Location saved = this.locations.saveAndFlush(location);
		this.audit.deactivated(saved, actor);
		return saved;
	}

	@Transactional
	Location reactivate(UUID id, UUID actor) {
		Location location = load(id);
		location.reactivate();
		Location saved = this.locations.saveAndFlush(location);
		this.audit.reactivated(saved, actor);
		return saved;
	}

	private Location load(UUID id) {
		return this.locations.findById(id)
			.orElseThrow(() -> new NotFoundException("location.not-found", "No location has the id " + id + "."));
	}

	/** Saves, turning a lost race on the unique code into the same answer the check gives. */
	private Location save(Location location) {
		try {
			return this.locations.saveAndFlush(location);
		}
		catch (DataIntegrityViolationException ex) {
			if (UnitSupport.violates(ex, UNIQUE_CODE_CONSTRAINT)) {
				throw duplicateCode(location.getCode());
			}
			throw ex;
		}
	}

	private static ConflictException duplicateCode(String code) {
		return new ConflictException("location.code-already-exists",
				"A location with the code " + code + " already exists in this institution.");
	}

	/** Everything about a location that an administrator can edit. */
	record LocationDetails(String code, String name, String nameSi, String nameTa, LocationType type, String address,
			String district, String contactPhone) {
	}

}
