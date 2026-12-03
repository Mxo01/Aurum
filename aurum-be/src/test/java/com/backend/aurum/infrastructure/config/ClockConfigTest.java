package com.backend.aurum.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

class ClockConfigTest {

	@Test
	void clock_registersTheSystemUtcClock_whenContextStarts() {
		// GIVEN
		try (
			AnnotationConfigApplicationContext mockContext = new AnnotationConfigApplicationContext(
				ClockConfig.class
			)
		) {
			// WHEN
			Clock testSubject = mockContext.getBean(Clock.class);

			// THEN
			assertThat(testSubject.getZone()).isEqualTo(ZoneOffset.UTC);
			assertThat(testSubject.instant()).isCloseTo(Instant.now(), within(1, ChronoUnit.SECONDS));
		}
	}
}
