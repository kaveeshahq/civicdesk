package com.civicdesk.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * A place an institution operates from: its head office, a district office, or a centre such
 * as the Polonnaruwa Rehabilitation Centre.
 */
@Entity
@Table(name = "location")
class Location extends OrganizationalUnit {

	@Enumerated(EnumType.STRING)
	@Column(name = "location_type", nullable = false, length = 30)
	private LocationType type;

	@Column(name = "address", length = 500)
	private String address;

	@Column(name = "district", length = 100)
	private String district;

	@Column(name = "contact_phone", length = 30)
	private String contactPhone;

	protected Location() {
	}

	static Location create(String code, String name, String nameSi, String nameTa, LocationType type,
			String address, String district, String contactPhone) {
		Location location = new Location();
		location.update(code, name, nameSi, nameTa, type, address, district, contactPhone);
		return location;
	}

	void update(String code, String name, String nameSi, String nameTa, LocationType type, String address,
			String district, String contactPhone) {
		rename(code, name, nameSi, nameTa);
		this.type = type;
		this.address = blankToNull(address);
		this.district = blankToNull(district);
		this.contactPhone = blankToNull(contactPhone);
	}

	@Override
	String kind() {
		return "location";
	}

	LocationType getType() {
		return this.type;
	}

	String getAddress() {
		return this.address;
	}

	String getDistrict() {
		return this.district;
	}

	String getContactPhone() {
		return this.contactPhone;
	}

}
