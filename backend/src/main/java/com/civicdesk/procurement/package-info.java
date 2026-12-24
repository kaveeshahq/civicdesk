/**
 * Procurement requests: asking for something to be bought, and following what becomes of it.
 *
 * <p>A request says what is wanted, line by line, why, and for which department. It gathers
 * the quotations suppliers gave, each with its scanned copy, and can recommend one of them. It
 * starts as a draft, which its writer changes freely, and is then handed in. From there it is
 * approved in two steps, by the department it is for and then by the institution, ordered,
 * received and closed; nobody decides a request they asked for themselves. What arrived and is
 * equipment is entered in the asset register. CivicDesk follows the request; it does not
 * replace procurement regulations or the accounts.
 *
 * <p>Cases and assets know nothing of procurement. This module asks about them through what
 * their own modules offer, tells a case's timeline what happened to a request that came from
 * it, asks the asset register to enter what was bought, and answers the register when it asks
 * which requests concern an asset.
 *
 * <p>Everything here is owned by one institution.
 */
package com.civicdesk.procurement;
