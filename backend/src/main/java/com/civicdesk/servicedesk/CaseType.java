package com.civicdesk.servicedesk;

/** The kind of case, which decides the stages it goes through. */
enum CaseType {

	/** Help with something: software, an account, the network. */
	SERVICE_REQUEST,

	/** A piece of equipment that has to be inspected and repaired, possibly somewhere else. */
	EQUIPMENT_REPAIR

}
