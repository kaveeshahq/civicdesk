package com.civicdesk.organization;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A department of an institution, such as IT, Finance or Administration. */
@Entity
@Table(name = "department")
class Department extends OrganizationalUnit {

	protected Department() {
	}

	static Department create(String code, String name, String nameSi, String nameTa) {
		Department department = new Department();
		department.rename(code, name, nameSi, nameTa);
		return department;
	}

	@Override
	String kind() {
		return "department";
	}

}
