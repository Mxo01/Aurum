package com.backend.aurum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.config.ConfigDataResourceNotFoundException;

class AurumApplicationTest {

	private static final String MISSING_CONFIG_RESOURCE = "does-not-exist.properties";

	private static final String MISSING_CONFIG_IMPORT =
		"--spring.config.import=classpath:" + MISSING_CONFIG_RESOURCE;

	@Test
	void main_failsFast_whenAnImportedConfigResourceIsMissing() {
		// WHEN
		try {
			AurumApplication.main(new String[] { MISSING_CONFIG_IMPORT });
			fail("Expected startup to fail on a missing imported config resource");
		} catch (ConfigDataResourceNotFoundException expectedException) {
			// THEN
			assertThat(expectedException).hasMessageContaining(MISSING_CONFIG_RESOURCE);
		}
	}
}
