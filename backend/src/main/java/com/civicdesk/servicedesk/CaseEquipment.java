package com.civicdesk.servicedesk;

/**
 * The piece of equipment a case is about, as the case describes it.
 *
 * @param description the equipment, in words
 * @param identifier its serial or inventory number, if the case gives one
 */
public record CaseEquipment(String description, String identifier) {
}
