package com.civicdesk.shared.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Title and description shown in the generated API documentation. */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

	@Bean
	OpenAPI civicDeskOpenApi() {
		return new OpenAPI().info(new Info().title("CivicDesk API").version("v1").description("""
				Government IT service, asset lifecycle and correspondence management platform.

				**Signing in from this page:** under "Sign-in", run "Get a CSRF token", then "Sign in" \
				with your email and password. The browser keeps the session cookie, so the other \
				endpoints then work until you sign out."""));
	}

}
