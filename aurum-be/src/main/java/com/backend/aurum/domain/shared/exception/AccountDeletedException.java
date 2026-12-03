package com.backend.aurum.domain.shared.exception;

/**
 * A request carries the identity of an account that was deleted. The tombstone is permanent, so the
 * request must be refused instead of creating a fresh account for the same subject.
 */
public class AccountDeletedException extends RuntimeException {

	public AccountDeletedException(String message) {
		super(message);
	}
}
