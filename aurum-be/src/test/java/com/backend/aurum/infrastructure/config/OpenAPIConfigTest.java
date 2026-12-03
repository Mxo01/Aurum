package com.backend.aurum.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.backend.aurum.infrastructure.exception.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;

class OpenAPIConfigTest {

	private static final String SECURITY_SCHEME_NAME = "bearerAuth";

	private static final String API_TITLE = "Aurum API";

	private static final String API_VERSION = "1.0";

	private static final String ERROR_SCHEMA_NAME = ApiErrorResponse.class.getSimpleName();

	private static final String EXISTING_SCHEMA_NAME = "ExistingSchema";

	private final OpenAPIConfig testSubject = new OpenAPIConfig();

	@Test
	void objectMapper_serializesDatesAsIsoStrings() {
		// WHEN
		ObjectMapper expectedMapper = testSubject.objectMapper();

		// THEN
		assertThat(expectedMapper.isEnabled(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)).isFalse();
	}

	@Test
	void customOpenAPI_documentsTheBearerSecurityScheme() {
		// WHEN
		OpenAPI expectedDocument = testSubject.customOpenAPI();

		// THEN
		assertThat(expectedDocument.getInfo().getTitle()).isEqualTo(API_TITLE);
		assertThat(expectedDocument.getInfo().getVersion()).isEqualTo(API_VERSION);
		assertThat(expectedDocument.getSecurity()).hasSize(1);
		assertThat(expectedDocument.getSecurity().getFirst().get(SECURITY_SCHEME_NAME)).isNotNull();
		SecurityScheme expectedScheme = expectedDocument
			.getComponents()
			.getSecuritySchemes()
			.get(SECURITY_SCHEME_NAME);
		assertThat(expectedScheme.getType()).isEqualTo(SecurityScheme.Type.HTTP);
		assertThat(expectedScheme.getScheme()).isEqualTo("bearer");
		assertThat(expectedScheme.getBearerFormat()).isEqualTo("JWT");
	}

	@Test
	void errorSchemasCustomizer_createsTheComponentsWhenTheDocumentHasNone() {
		// GIVEN
		GlobalOpenApiCustomizer testSubjectCustomizer = testSubject.errorSchemasCustomizer();
		OpenAPI mockDocument = new OpenAPI();
		assertThat(mockDocument.getComponents()).isNull();

		// WHEN
		testSubjectCustomizer.customise(mockDocument);

		// THEN
		assertThat(mockDocument.getComponents()).isNotNull();
		assertThat(mockDocument.getComponents().getSchemas()).containsKey(ERROR_SCHEMA_NAME);
	}

	@Test
	void errorSchemasCustomizer_keepsTheExistingComponents() {
		// GIVEN
		GlobalOpenApiCustomizer testSubjectCustomizer = testSubject.errorSchemasCustomizer();
		Components mockComponents = new Components();
		mockComponents.addSchemas(EXISTING_SCHEMA_NAME, new Schema<>().type("object"));
		OpenAPI mockDocument = new OpenAPI().components(mockComponents);

		// WHEN
		testSubjectCustomizer.customise(mockDocument);

		// THEN
		assertThat(mockDocument.getComponents()).isSameAs(mockComponents);
		assertThat(mockDocument.getComponents().getSchemas()).containsKeys(
			EXISTING_SCHEMA_NAME,
			ERROR_SCHEMA_NAME
		);
	}
}
