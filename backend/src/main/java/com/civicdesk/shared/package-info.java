/**
 * Technical building blocks used by every business module: error handling, security
 * configuration, request tracing, persistence support and API documentation.
 *
 * <p>This module holds no business logic and must not depend on any business module.
 * It is an open module, so business modules may use its sub-packages directly.
 */
@org.springframework.modulith.ApplicationModule(type = org.springframework.modulith.ApplicationModule.Type.OPEN)
package com.civicdesk.shared;
