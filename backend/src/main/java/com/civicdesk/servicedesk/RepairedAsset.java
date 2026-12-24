package com.civicdesk.servicedesk;

import java.util.UUID;

/** How many repair cases named an asset. */
public record RepairedAsset(UUID assetId, long repairs) {
}
