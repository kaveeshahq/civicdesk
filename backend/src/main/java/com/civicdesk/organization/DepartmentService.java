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
 * Use cases for an institution's departments. Every method works on the current institution
 * only; a department of another institution simply does not exist as far as this class can
 * tell.
 */
@Service
class DepartmentService {

	private static final String UNIQUE_CODE_CONSTRAINT = "uq_department_code";

	private final DepartmentRepository departments;

	private final StructureAudit audit;

	DepartmentService(DepartmentRepository departments, StructureAudit audit) {
		this.departments = departments;
		this.audit = audit;
	}

	@Transactional
	Department create(String code, String name, String nameSi, String nameTa, UUID actor) {
		if (this.departments.existsByCode(code)) {
			throw duplicateCode(code);
		}
		Department created = save(Department.create(code, name, nameSi, nameTa));
		this.audit.created(created, actor);
		return created;
	}

	@Transactional(readOnly = true)
	Department get(UUID id) {
		return load(id);
	}

	@Transactional(readOnly = true)
	Page<Department> search(Boolean active, String search, Pageable pageable) {
		UnitSupport.requireSortable(pageable);
		return this.departments.findAll(UnitSupport.matching(active, search), pageable);
	}

	/**
	 * @param expectedVersion the version the caller last read; the update is refused if the
	 * department has been changed since
	 * @param actor the membership of whoever is making the change
	 */
	@Transactional
	Department update(UUID id, long expectedVersion, String code, String name, String nameSi, String nameTa,
			UUID actor) {
		Department department = load(id);
		if (department.getVersion() != expectedVersion) {
			throw staleVersion();
		}
		// Checked before the department is touched, so the lookup does not trigger a save
		// of the half-finished change.
		if (!department.getCode().equals(code) && this.departments.existsByCode(code)) {
			throw duplicateCode(code);
		}
		String before = StructureAudit.named(department);
		department.rename(code, name, nameSi, nameTa);
		Department saved = save(department);
		this.audit.changed(saved, before, actor);
		return saved;
	}

	@Transactional
	Department deactivate(UUID id, UUID actor) {
		Department department = load(id);
		department.deactivate();
		Department saved = this.departments.saveAndFlush(department);
		this.audit.deactivated(saved, actor);
		return saved;
	}

	@Transactional
	Department reactivate(UUID id, UUID actor) {
		Department department = load(id);
		department.reactivate();
		Department saved = this.departments.saveAndFlush(department);
		this.audit.reactivated(saved, actor);
		return saved;
	}

	private Department load(UUID id) {
		return this.departments.findById(id)
			.orElseThrow(() -> new NotFoundException("department.not-found", "No department has the id " + id + "."));
	}

	/** Saves, turning a lost race on the unique code into the same answer the check gives. */
	private Department save(Department department) {
		try {
			return this.departments.saveAndFlush(department);
		}
		catch (DataIntegrityViolationException ex) {
			if (UnitSupport.violates(ex, UNIQUE_CODE_CONSTRAINT)) {
				throw duplicateCode(department.getCode());
			}
			throw ex;
		}
	}

	private static ConflictException duplicateCode(String code) {
		return new ConflictException("department.code-already-exists",
				"A department with the code " + code + " already exists in this institution.");
	}

	private static ConflictException staleVersion() {
		return new ConflictException("department.stale-version",
				"The department was changed after you loaded it. Reload it and apply your changes again.");
	}

}
