package com.backend.aurum.infrastructure.mcp;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * The MCP resource server's own identity: the canonical resource URI, the audience
 * the access token must be issued for, and the authorization server issuer.
 *
 * <p>The audience is the Auth0 API identifier. It defaults to the resource URI, which
 * is the value Auth0 recommends and the only value that makes RFC 8707 audience
 * binding meaningful. It is kept configurable for tenants that cannot use the URL as
 * the API identifier.
 */
@Component
public class McpSettings {

	private static final String RESOURCE_URL_PROPERTY = "mcp.resource-url";
	private static final String AUDIENCE_PROPERTY = "mcp.audience";
	private static final String AUDIENCE_COLLISION =
		"mcp.audience must differ from the web audience, or a browser token would be accepted by the MCP endpoint";

	private final String resourceUrl;
	private final String audience;
	private final String issuer;
	private final String metadataUrl;

	public McpSettings(
		@Value("${mcp.resource-url}") String resourceUrl,
		@Value("${mcp.audience:}") String audience,
		@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
		@Value("${spring.security.oauth2.resourceserver.jwt.audiences:}") String webAudiences
	) {
		this.resourceUrl = McpResourceMetadata.canonicalResource(resourceUrl);
		boolean hasConfiguredAudience = StringUtils.hasText(audience);
		// The audience must match the token's `aud` claim byte for byte, so it is
		// validated but never normalized. Only the resource URI is canonicalized.
		this.audience = hasConfiguredAudience ? configuredAudience(audience) : this.resourceUrl;
		// An explicit audience equal to the web one would let a browser token through the
		// MCP decoder, which is exactly the boundary the separate resource is for. Both
		// sides are compared in canonical form so a trailing slash cannot hide the
		// collision; the default is exempt because it only echoes the resource URI the
		// operator already chose.
		if (
			hasConfiguredAudience && webAudienceValues(webAudiences).contains(collisionKey(this.audience))
		) {
			throw new IllegalArgumentException(AUDIENCE_COLLISION);
		}
		this.issuer = canonicalIssuer(issuer);
		this.metadataUrl = McpResourceMetadata.protectedResourceMetadataUrl(this.resourceUrl);
	}

	private static String configuredAudience(String audience) {
		try {
			return McpResourceMetadata.resourceUri(audience).toString();
		} catch (IllegalArgumentException e) {
			// The shared validator names the default property; here the bad value came
			// from mcp.audience, so the message must say so.
			throw new IllegalArgumentException(
				e.getMessage().replace(RESOURCE_URL_PROPERTY, AUDIENCE_PROPERTY),
				e.getCause()
			);
		}
	}

	private static Set<String> webAudienceValues(String raw) {
		if (!StringUtils.hasText(raw)) {
			return Set.of();
		}

		return Arrays.stream(raw.split(","))
			.map(String::trim)
			.filter(StringUtils::hasText)
			.map(McpSettings::collisionKey)
			.collect(Collectors.toUnmodifiableSet());
	}

	// Collision detection only: the audience is matched byte for byte against tokens,
	// but a trailing slash must not hide a web audience from this guard. A web audience
	// that is not a URI keeps its trimmed literal and simply never collides.
	private static String collisionKey(String value) {
		try {
			return McpResourceMetadata.canonicalResource(value);
		} catch (IllegalArgumentException e) {
			return value.trim();
		}
	}

	private static String canonicalIssuer(String issuer) {
		if (!StringUtils.hasText(issuer)) {
			throw new IllegalArgumentException("Authorization server issuer must be configured");
		}

		URI uri;
		try {
			uri = new URI(issuer.trim());
		} catch (URISyntaxException e) {
			throw new IllegalArgumentException("Authorization server issuer is not a valid URI", e);
		}

		if (
			!uri.isAbsolute() ||
			uri.getHost() == null ||
			uri.getQuery() != null ||
			uri.getFragment() != null
		) {
			throw new IllegalArgumentException(
				"Authorization server issuer must be an absolute http(s) URI"
			);
		}

		return uri.toString();
	}

	public String resourceUrl() {
		return resourceUrl;
	}

	public String audience() {
		return audience;
	}

	public String issuer() {
		return issuer;
	}

	public String metadataUrl() {
		return metadataUrl;
	}
}
