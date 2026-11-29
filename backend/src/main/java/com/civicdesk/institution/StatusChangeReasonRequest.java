package com.civicdesk.institution;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Suspending or deactivating an institution must be explained. */
record StatusChangeReasonRequest(@NotBlank @Size(max = 500) String reason) {
}
