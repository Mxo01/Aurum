package com.backend.aurum.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PictureDecodeBudgetTest {

	private static final int TOTAL_PERMITS = 1;

	private final PictureDecodeBudget testSubject = new PictureDecodeBudget();

	@Test
	void tryAcquire_grantsOnlyTheConfiguredPermits() {
		// WHEN / THEN
		assertThat(testSubject.tryAcquire()).isTrue();
		assertThat(testSubject.tryAcquire()).isFalse();
	}

	@Test
	void release_returnsThePermitToTheBudget() {
		// GIVEN
		testSubject.tryAcquire();

		// WHEN
		testSubject.release();

		// THEN
		assertThat(testSubject.tryAcquire()).isTrue();
	}

	@Test
	void availablePermits_reportsTheWholeBudget() {
		// WHEN / THEN
		assertThat(testSubject.availablePermits()).isEqualTo(TOTAL_PERMITS);
	}
}
