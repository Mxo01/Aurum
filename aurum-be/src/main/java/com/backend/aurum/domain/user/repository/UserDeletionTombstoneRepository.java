package com.backend.aurum.domain.user.repository;

import com.backend.aurum.domain.user.model.UserDeletionTombstone;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserDeletionTombstoneRepository
	extends JpaRepository<UserDeletionTombstone, String> {}
