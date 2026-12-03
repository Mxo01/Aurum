package com.backend.aurum.infrastructure.mcp;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects browser requests from origins the MCP server does not trust.
 *
 * <p>MCP clients are not browsers and send no Origin header. Accepting an arbitrary
 * Origin is what makes DNS-rebinding and cross-site requests possible, so when an
 * Origin is present it must match the configured allowlist exactly. An empty
 * allowlist therefore blocks every browser origin and leaves native clients alone.
 */
public final class McpOriginValidationFilter extends OncePerRequestFilter {

	static final String MCP_PATH = "/mcp";

	private final Set<String> allowedOrigins;

	public McpOriginValidationFilter(String allowedOrigins) {
		this.allowedOrigins = parse(allowedOrigins);
	}

	private static Set<String> parse(String raw) {
		if (raw == null || raw.isBlank()) {
			return Set.of();
		}

		Set<String> origins = new LinkedHashSet<>();
		Arrays.stream(raw.split(","))
			.map(String::trim)
			.filter(origin -> !origin.isEmpty())
			.map(origin -> origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin)
			.forEach(origins::add);
		return Set.copyOf(origins);
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !MCP_PATH.equals(normalizePath(request.getRequestURI()));
	}

	/**
	 * Collapses the request path to the form Spring routes on, so an encoded or
	 * segment-laden variant of {@code /mcp} cannot slip past the filter.
	 *
	 * <p>Decoding happens once, as the container does it: a double-encoded slash stays
	 * encoded and therefore never becomes a separator. A path whose escape cannot be
	 * decoded is returned untouched instead of being guessed at; the container rejects
	 * such a request before routing, while inventing a decoded form could only widen the
	 * filter.
	 */
	static String normalizePath(String requestUri) {
		if (requestUri == null) {
			return null;
		}

		String decoded;
		try {
			decoded = percentDecode(requestUri);
		} catch (IllegalArgumentException malformedEscape) {
			return requestUri;
		}

		Deque<String> segments = new ArrayDeque<>();
		for (String rawSegment : decoded.split("/")) {
			String segment = stripPathParameters(rawSegment);
			if (segment.isEmpty() || ".".equals(segment)) {
				continue;
			}
			if ("..".equals(segment)) {
				if (!segments.isEmpty()) {
					segments.removeLast();
				}
				continue;
			}
			segments.addLast(segment);
		}

		return "/" + String.join("/", segments);
	}

	private static String stripPathParameters(String segment) {
		int parameters = segment.indexOf(';');
		return parameters < 0 ? segment : segment.substring(0, parameters);
	}

	private static String percentDecode(String raw) {
		if (raw.indexOf('%') < 0) {
			return raw;
		}

		StringBuilder decoded = new StringBuilder(raw.length());
		int index = 0;
		while (index < raw.length()) {
			if (raw.charAt(index) != '%') {
				decoded.append(raw.charAt(index));
				index++;
				continue;
			}

			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			while (index < raw.length() && raw.charAt(index) == '%') {
				if (index + 2 >= raw.length()) {
					throw new IllegalArgumentException("Truncated percent escape");
				}
				int high = Character.digit(raw.charAt(index + 1), 16);
				int low = Character.digit(raw.charAt(index + 2), 16);
				if (high < 0 || low < 0) {
					throw new IllegalArgumentException("Malformed percent escape");
				}
				bytes.write((high << 4) | low);
				index += 3;
			}
			decoded.append(bytes.toString(StandardCharsets.UTF_8));
		}

		return decoded.toString();
	}

	@Override
	protected void doFilterInternal(
		HttpServletRequest request,
		HttpServletResponse response,
		FilterChain filterChain
	) throws ServletException, IOException {
		String origin = request.getHeader(HttpHeaders.ORIGIN);
		if (origin == null || allowedOrigins.contains(origin)) {
			filterChain.doFilter(request, response);
			return;
		}

		response.setStatus(HttpServletResponse.SC_FORBIDDEN);
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		response
			.getWriter()
			.write("{\"error\":\"invalid_origin\",\"error_description\":\"Origin not allowed\"}");
	}
}
