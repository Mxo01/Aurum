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
		boolean configuredAudience = StringUtils.hasText(audience);
		// The audience must match the token's `aud` claim byte for byte, so it is
		// validated but never normalized. Only the resource URI is canonicalized.
		this.audience = configuredAudience
			? McpResourceMetadata.resourceUri(audience).toString()
			: this.resourceUrl;
		// An explicit audience equal to the web one would let a browser token through the
		// MCP decoder, which is exactly the boundary the separate resource is for. The
		// default is exempt: it only echoes the resource URI the operator already chose.
		if (configuredAudience && webAudienceValues(webAudiences).contains(this.audience)) {
			throw new IllegalArgumentException(AUDIENCE_COLLISION);
		}
		this.issuer = canonicalIssuer(issuer);
		this.metadataUrl = McpResourceMetadata.protectedResourceMetadataUrl(this.resourceUrl);
	}

	private static Set<String> webAudienceValues(String raw) {
		if (!StringUtils.hasText(raw)) {
			return Set.of();
		}

		return Arrays.stream(raw.split(","))
			.map(String::trim)
			.filter(StringUtils::hasText)
			.collect(Collectors.toUnmodifiableSet());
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
