package com.backend.aurum.domain.user.service;

import java.util.concurrent.Semaphore;
import org.springframework.stereotype.Component;

/**
 * A decode allocates the whole pixel buffer on the heap, so concurrent uploads multiply the
 * per-image ceiling by the number of requests in flight. One permit keeps the decode phase to a
 * single image at a time, which caps the heap a burst can claim without touching each image's own
 * ceiling.
 */
@Component
public class PictureDecodeBudget {

	private static final int CONCURRENT_DECODES = 1;

	private final Semaphore permits = new Semaphore(CONCURRENT_DECODES);

	public boolean tryAcquire() {
		return permits.tryAcquire();
	}

	public void release() {
		permits.release();
	}

	int availablePermits() {
		return permits.availablePermits();
	}
}
