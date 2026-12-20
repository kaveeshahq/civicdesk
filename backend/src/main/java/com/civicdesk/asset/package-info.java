/**
 * The asset register: the institution's IT equipment, one entry per piece.
 *
 * <p>An entry says what a piece of equipment is, how the institution identifies it, where it
 * is kept, who holds it, what state it is in, when and from whom it was bought, and what work
 * has been done on it. Until this register existed, a piece of equipment was only words typed
 * on a case or a transfer.
 *
 * <p>Cases and transfers can name an asset, and they depend on this module to do so. This
 * module depends on neither. What it needs to know of them it asks through questions it
 * defines itself and they answer: {@link com.civicdesk.asset.AssetCases} and
 * {@link com.civicdesk.asset.AssetRecordSource}. What happens to an asset on a journey it is
 * told through {@link com.civicdesk.asset.AssetJourneys}, and decides for itself what that
 * means for where the asset is.
 *
 * <p>Everything here is owned by one institution.
 */
package com.civicdesk.asset;
