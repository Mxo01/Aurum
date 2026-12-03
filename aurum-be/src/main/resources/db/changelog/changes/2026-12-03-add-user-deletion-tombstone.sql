--liquibase formatted sql

-- A deleted account must stay deleted even while a token it already issued is still valid. The
-- tombstone is keyed by the Auth0 subject, holds no personal data other than the subject, and is
-- written in the same transaction that removes the local user row.
--changeset aurum:2026-12-03-add-user-deletion-tombstone
CREATE TABLE user_deletion_tombstones (
    jwt_id VARCHAR(255) PRIMARY KEY,
    deleted_at TIMESTAMP NOT NULL DEFAULT now()
);
--rollback DROP TABLE IF EXISTS user_deletion_tombstones;
