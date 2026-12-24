package com.civicdesk.shared.security;

/**
 * Names of the permissions checked by the application. Endpoints are guarded by what a user
 * may do, not by what kind of user they are, so new roles can be introduced later without
 * touching the endpoints.
 *
 * <p>Permissions starting with {@code institution.} are held within one institution. A user
 * has them only on requests for an institution in which their role grants them.
 */
public final class Authorities {

	/** Create, change, activate, suspend and deactivate institutions. Platform Administrators only. */
	public static final String PLATFORM_INSTITUTION_MANAGE = "platform.institution.manage";

	/** Read the platform's own audit log: sign-ins, and what Platform Administrators did. */
	public static final String PLATFORM_AUDIT_VIEW = "platform.audit.view";

	/** See who belongs to the institution and which roles they hold. */
	public static final String INSTITUTION_MEMBER_VIEW = "institution.member.view";

	/** Invite people, assign and remove roles, suspend and remove members. */
	public static final String INSTITUTION_MEMBER_MANAGE = "institution.member.manage";

	/** See the institution's departments and locations. */
	public static final String INSTITUTION_STRUCTURE_VIEW = "institution.structure.view";

	/** Create and change the institution's departments and locations. */
	public static final String INSTITUTION_STRUCTURE_MANAGE = "institution.structure.manage";

	/** Report an IT case, and see and follow the cases one has reported. */
	public static final String INSTITUTION_CASE_REPORT = "institution.case.report";

	/** See the cases of one's own department. */
	public static final String INSTITUTION_CASE_VIEW_DEPARTMENT = "institution.case.view-department";

	/** See every case in the institution. */
	public static final String INSTITUTION_CASE_VIEW_ALL = "institution.case.view-all";

	/** Work on cases: edit them, assign them, move them through their stages, close them. */
	public static final String INSTITUTION_CASE_MANAGE = "institution.case.manage";

	/** Decide a case that is waiting for approval. */
	public static final String INSTITUTION_CASE_APPROVE = "institution.case.approve";

	/** See the correspondence register: the letters the institution has received and sent. */
	public static final String INSTITUTION_CORRESPONDENCE_VIEW = "institution.correspondence.view";

	/** Keep the correspondence register: enter letters and keep their entries up to date. */
	public static final String INSTITUTION_CORRESPONDENCE_MANAGE = "institution.correspondence.manage";

	/** See equipment transfers: what is moving between which places, and where it has got to. */
	public static final String INSTITUTION_TRANSFER_VIEW = "institution.transfer.view";

	/** Look after equipment transfers: ask for them and keep their records up to date. */
	public static final String INSTITUTION_TRANSFER_MANAGE = "institution.transfer.manage";

	/** See the asset register: the institution's IT equipment and what is known about each piece. */
	public static final String INSTITUTION_ASSET_VIEW = "institution.asset.view";

	/** Keep the asset register: enter equipment and keep its entries up to date. */
	public static final String INSTITUTION_ASSET_MANAGE = "institution.asset.manage";

	/** See the equipment one holds oneself. Every member has this. */
	public static final String INSTITUTION_ASSET_VIEW_OWN = "institution.asset.view-own";

	/** See the equipment that was given out to one's own department. */
	public static final String INSTITUTION_ASSET_VIEW_DEPARTMENT = "institution.asset.view-department";

	/** See every incident in full: its description, timeline, cases and who is responsible. */
	public static final String INSTITUTION_INCIDENT_VIEW = "institution.incident.view";

	/** Record incidents, correct them, move them through their stages and link cases to them. */
	public static final String INSTITUTION_INCIDENT_MANAGE = "institution.incident.manage";

	/** See, in short, what is disrupted right now. Every member has this. */
	public static final String INSTITUTION_INCIDENT_VIEW_CURRENT = "institution.incident.view-current";

	/** See problems: the causes behind repeated trouble, known issues and what is being done. */
	public static final String INSTITUTION_PROBLEM_VIEW = "institution.problem.view";

	/** Record problems, work on them, link incidents and cases to them and keep their actions. */
	public static final String INSTITUTION_PROBLEM_MANAGE = "institution.problem.manage";

	/** Write procurement requests, see and work on their own, and add quotations to them. */
	public static final String INSTITUTION_PROCUREMENT_REQUEST = "institution.procurement.request";

	/** See the procurement requests made for the department they are placed in. */
	public static final String INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT = "institution.procurement.view-department";

	/** See every procurement request and work on any of them. */
	public static final String INSTITUTION_PROCUREMENT_MANAGE = "institution.procurement.manage";

	/** Approve or reject the procurement requests made for the department they are placed in: the first step. */
	public static final String INSTITUTION_PROCUREMENT_APPROVE_DEPARTMENT = "institution.procurement.approve-department";

	/**
	 * Give a procurement request its final approval, or reject it. Also stands in for the first
	 * step where the department has nobody else who could take it.
	 */
	public static final String INSTITUTION_PROCUREMENT_APPROVE = "institution.procurement.approve";

	/**
	 * Open the reports. Which of them, and whether for the whole institution or one's own
	 * department only, follows from what the member may see of the records a report counts.
	 */
	public static final String INSTITUTION_REPORT_VIEW = "institution.report.view";

	/**
	 * Read the institution's audit log: who did what, and when. It tells of every record, so
	 * it is for those who may see every record and answer for the institution.
	 */
	public static final String INSTITUTION_AUDIT_VIEW = "institution.audit.view";

	private Authorities() {
	}

}
