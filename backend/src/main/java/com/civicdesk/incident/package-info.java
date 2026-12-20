/**
 * Incidents: something that disrupts IT for many people at once, such as the network being
 * down at a centre or email not working.
 *
 * <p>An incident is recorded by IT staff and followed from the moment the disruption began
 * until things work again and it is closed. One person's broken computer is not an incident;
 * it stays a case. The cases people report about a disruption are made part of its incident,
 * so thirty reports of one outage are handled once.
 *
 * <p>Cases know nothing of incidents; this module tells their timelines what happens. The
 * asset register knows nothing of incidents either; this module answers when it asks which
 * incidents an asset was at fault in.
 *
 * <p>Everything here is owned by one institution.
 */
package com.civicdesk.incident;
