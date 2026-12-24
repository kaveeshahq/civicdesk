package com.civicdesk.incident;

/**
 * What is disrupted right now.
 *
 * @param current incidents that are open, being investigated or only worked around
 * @param major how many of those are major
 */
public record IncidentSummary(long current, long major) {
}
