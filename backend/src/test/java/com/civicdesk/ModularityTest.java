package com.civicdesk;

import org.junit.jupiter.api.Test;

import org.springframework.modulith.core.ApplicationModules;

/**
 * Fails the build if a module reaches into another module's internals or if modules depend
 * on each other in a cycle. Each direct sub-package of {@code com.civicdesk} is one module.
 */
class ModularityTest {

	@Test
	void modulesRespectTheirBoundaries() {
		ApplicationModules.of(CivicDeskApplication.class).verify();
	}

}
