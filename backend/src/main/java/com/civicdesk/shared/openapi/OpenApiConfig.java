package com.civicdesk.shared.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Title, description and sign-in method shown in the generated API documentation. Declaring
 * the sign-in method gives the Swagger page an "Authorize" button, so the endpoints can be
 * tried from the browser.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

	private static final String BASIC_AUTH = "basicAuth";

	@Bean
	OpenAPI civicDeskOpenApi() {
		return new OpenAPI()
			.info(new Info().title("CivicDesk API")
				.version("v1")
				.description("Government IT service, asset lifecycle and correspondence management platform."))
			.components(new Components().addSecuritySchemes(BASIC_AUTH,
					new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic")))
			.addSecurityItem(new SecurityRequirement().addList(BASIC_AUTH));
	}

}
