package com.civicdesk.incident;

/**
 * Numbers about the incidents of the current institution, for reports. Nothing here asks who
 * is reading: whoever uses it makes sure the reader may see what is disrupted.
 */
public interface IncidentFigures {

	IncidentSummary summary();

}
