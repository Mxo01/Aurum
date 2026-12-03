package com.backend.aurum.domain.auth.service;

import com.auth0.client.auth.AuthAPI;
import com.auth0.client.mgmt.ManagementApi;
import com.auth0.exception.Auth0Exception;
import com.auth0.json.auth.TokenHolder;
import com.auth0.net.TokenRequest;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class Auth0ManagementService {

	@Value("${auth0.management.domain}")
	private String domain;

	@Value("${auth0.management.clientId}")
	private String clientId;

	@Value("${auth0.management.clientSecret}")
	private String clientSecret;

	// The management API is called from request threads; without these guarantees a
	// concurrent first request can mint several tokens and publish a stale expiry.
	private volatile String cachedToken;
	private volatile Instant expiresAt;

	public synchronized String getAccessToken() throws Auth0Exception {
		if (
			cachedToken != null && expiresAt != null && Instant.now().isBefore(expiresAt.minusSeconds(60))
		) {
			log.debug("Auth0ManagementService#getAccessToken - Returning cached Auth0 management token");
			return cachedToken;
		}

		log.debug(
			"Auth0ManagementService#getAccessToken - Cached token missing or expired, requesting new token from Auth0"
		);
		AuthAPI authAPI = AuthAPI.newBuilder(domain, clientId, clientSecret).build();
		TokenRequest tokenRequest = authAPI.requestToken("https://" + domain + "/api/v2/");
		TokenHolder holder = tokenRequest.execute().getBody();

		this.cachedToken = holder.getAccessToken();
		this.expiresAt = Instant.now().plusSeconds(holder.getExpiresIn());
		log.info(
			"Auth0ManagementService#getAccessToken - New management token obtained, expires in {} seconds",
			holder.getExpiresIn()
		);

		return cachedToken;
	}

	public ManagementApi getManagementAPI() throws Auth0Exception {
		return ManagementApi.builder().domain(domain).token(getAccessToken()).build();
	}
}
