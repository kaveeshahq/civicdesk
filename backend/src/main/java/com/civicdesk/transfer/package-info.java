/**
 * Equipment transfers: a piece of equipment moving from one place to another, such as a broken
 * computer sent from a centre to Head Office for inspection.
 *
 * <p>A transfer records who asked for the move, where the item is coming from and going to,
 * when it left and arrived and in whose hands, so that nobody has to ask around to find out
 * where a piece of equipment is.
 *
 * <p>A transfer can belong to a case. The case's timeline is then told what happens to the
 * transfer, and the case follows its equipment when it leaves and arrives. Cases know nothing
 * of transfers; this module tells them.
 *
 * <p>A transfer can name the asset it carries. The asset register is then told when the item
 * leaves and arrives, and decides for itself where that leaves the asset. The register knows
 * nothing of transfers; this module tells it, and answers when it asks which transfers moved
 * an asset.
 *
 * <p>Everything here is owned by one institution.
 */
package com.civicdesk.transfer;
