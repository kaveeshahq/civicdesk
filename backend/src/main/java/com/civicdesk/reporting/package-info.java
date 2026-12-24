/**
 * Reports: numbers for those who run IT and the institution. How many cases are pending and
 * done, how long repairs take, what breaks, what the institution owns, what maintenance cost,
 * and who has how much work.
 *
 * <p>This module owns no records. Each module that does offers its numbers through an
 * interface of its own ({@link com.civicdesk.servicedesk.CaseFigures}, {@link
 * com.civicdesk.asset.AssetFigures} and so on) and counts them itself, in the database, each
 * time it is asked: nothing is kept, so a report is never out of date.
 *
 * <p>What this module adds is the question of who is reading. <strong>A report never counts
 * records its reader could not open.</strong> Someone who sees every case gets the whole
 * institution; a department manager gets their own department and nothing else; someone who
 * sees no cases gets no report about cases. {@link com.civicdesk.reporting.ReportReader}
 * decides that once, for every report.
 */
package com.civicdesk.reporting;
