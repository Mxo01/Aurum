package com.backend.aurum.domain.user.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Marks a deleted account so a still-valid token cannot create it again.
 *
 * <p>It holds the Auth0 subject and nothing else: the deleted user's profile and data are gone, and
 * the tombstone is the only durable trace that the subject must never be provisioned again.
 */
@Entity
@Table(name = "user_deletion_tombstones")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class UserDeletionTombstone {

	@Id
	@Column(name = "jwt_id", nullable = false, length = 255)
	private String jwtId;
}
