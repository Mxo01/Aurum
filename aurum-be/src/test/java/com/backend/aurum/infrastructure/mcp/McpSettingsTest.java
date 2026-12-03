package com.backend.aurum.infrastructure.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class McpSettingsTest {

	private static final String RESOURCE_URL = "https://api.test.com/mcp";
	private static final String ISSUER = "https://auth.test.com/";
	private static final String WEB_AUDIENCE = "https://web.test.com";
	private static final String OTHER_WEB_AUDIENCE = "https://app.test.com";
	private static final String AUDIENCE_COLLISION =
		"mcp.audience must differ from the web audience, or a browser token would be accepted by the MCP endpoint";

	@Test
	void audienceDefaultsToTheResourceUri() {
		McpSettings testSubject = new McpSettings(RESOURCE_URL, "", ISSUER, WEB_AUDIENCE);

		assertThat(testSubject.resourceUrl()).isEqualTo(RESOURCE_URL);
		assertThat(testSubject.audience()).isEqualTo(RESOURCE_URL);
		assertThat(testSubject.metadataUrl()).isEqualTo(
			"https://api.test.com/.well-known/oauth-protected-resource/mcp"
		);
	}

	@Test
	void explicitAudienceIsKept() {
		McpSettings testSubject = new McpSettings(
			RESOURCE_URL,
			"https://mcp.test.com",
			ISSUER,
			WEB_AUDIENCE
		);

		assertThat(testSubject.audience()).isEqualTo("https://mcp.test.com");
	}

	@Test
	void resourceIsCanonicalizedButTheAudienceIsKeptExactly() {
		McpSettings testSubject = new McpSettings(
			"https://api.test.com/mcp/",
			"https://api.test.com/mcp/",
			ISSUER,
			WEB_AUDIENCE
		);

		assertThat(testSubject.resourceUrl()).isEqualTo(RESOURCE_URL);
		assertThat(testSubject.audience()).isEqualTo("https://api.test.com/mcp/");
	}

	@Test
	void rejectsAnExplicitAudienceEqualToTheWebAudience() {
		assertThatThrownBy(() -> new McpSettings(RESOURCE_URL, WEB_AUDIENCE, ISSUER, WEB_AUDIENCE))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage(AUDIENCE_COLLISION);
	}

	@Test
	void rejectsAnExplicitAudienceEqualToAnyOfSeveralWebAudiences() {
		assertThatThrownBy(() ->
			new McpSettings(RESOURCE_URL, WEB_AUDIENCE, ISSUER, OTHER_WEB_AUDIENCE + ", " + WEB_AUDIENCE)
		)
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage(AUDIENCE_COLLISION);
	}

	@Test
	void defaultsTheAudienceToTheResourceUriWhenNoWebAudienceIsConfigured() {
		McpSettings testSubject = new McpSettings(RESOURCE_URL, "", ISSUER, "");

		assertThat(testSubject.audience()).isEqualTo(RESOURCE_URL);
	}

	@Test
	void defaultsTheAudienceToTheResourceUriEvenWhenItMatchesTheWebAudience() {
		McpSettings testSubject = new McpSettings(RESOURCE_URL, "", ISSUER, RESOURCE_URL);

		assertThat(testSubject.audience()).isEqualTo(RESOURCE_URL);
	}

	@Test
	void rejectsAnInvalidResource() {
		assertThatThrownBy(() -> new McpSettings("not-a-uri", "", ISSUER, WEB_AUDIENCE)).isInstanceOf(
			IllegalArgumentException.class
		);
	}

	@Test
	void rejectsAnInvalidIssuer() {
		assertThatThrownBy(() ->
			new McpSettings(RESOURCE_URL, "", "not-a-uri", WEB_AUDIENCE)
		).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsABlankIssuer() {
		assertThatThrownBy(() -> new McpSettings(RESOURCE_URL, "", " ", WEB_AUDIENCE)).isInstanceOf(
			IllegalArgumentException.class
		);
	}
}
