package com.backend.aurum.infrastructure.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;

/**
 * Installs the request-body ceiling ahead of every other filter, so an oversized body is
 * rejected before authentication or the MCP transport gets to read it.
 */
@Configuration
public class RequestBodySizeLimitConfig {

	@Bean
	public FilterRegistrationBean<RequestBodySizeLimitFilter> requestBodySizeLimitFilter(
		@Value(
			"${" + RequestBodySizeLimitFilter.MAX_REQUEST_BODY_SIZE_PROPERTY + ":}"
		) String configuredMaxBodySize,
		ObjectMapper objectMapper
	) {
		DataSize maxBodySize = StringUtils.hasText(configuredMaxBodySize)
			? DataSize.parse(configuredMaxBodySize)
			: RequestBodySizeLimitFilter.DEFAULT_MAX_REQUEST_BODY_SIZE;
		FilterRegistrationBean<RequestBodySizeLimitFilter> registration = new FilterRegistrationBean<>(
			new RequestBodySizeLimitFilter(maxBodySize.toBytes(), objectMapper)
		);
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
		registration.addUrlPatterns("/*");
		registration.setName("requestBodySizeLimitFilter");
		return registration;
	}
}
