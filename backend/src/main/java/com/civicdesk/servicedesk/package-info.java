/**
 * IT cases: a problem someone reported, followed from the report to its close.
 *
 * <p>There are two kinds of case. A service request is help with something (software, an
 * account, the network). An equipment repair follows a piece of equipment through being
 * sent away, inspected, repaired and returned. Each kind has its own stages.
 *
 * <p>A case can name the asset it is about. It then describes the equipment as the asset
 * register did at that moment. The register knows nothing of cases; this module answers when
 * it asks which cases name an asset.
 *
 * <p>Everything here is owned by one institution. Who may see a case depends on their role:
 * the person who reported it, the manager of its department, and IT staff.
 */
package com.civicdesk.servicedesk;
