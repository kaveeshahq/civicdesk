package com.civicdesk.identity;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/**
 * Credentials for the first Platform Administrator, supplied through the environment
 * ({@code CIVICDESK_BOOTSTRAP_PLATFORM_ADMIN_EMAIL} and {@code ..._PASSWORD}). They are used
 * once, on the first start, and should be removed from the environment afterwards.
 */
@ConfigurationProperties("civicdesk.bootstrap.platform-admin")
record BootstrapPlatformAdminProperties(String email, String password,
		@DefaultValue("Platform Administrator") String displayName) {

	boolean isProvided() {
		return StringUtils.hasText(this.email) || StringUtils.hasText(this.password);
	}

	/** Never print the password, even by accident in a log line. */
	@Override
	public String toString() {
		return "BootstrapPlatformAdminProperties[email=" + this.email + ", password=<hidden>]";
	}

}
