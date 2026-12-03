--liquibase formatted sql

-- users.locale was a JVM ordinal, so reordering the enum silently renamed every user's language.
-- The column becomes the enum name: 0=EN_US, 1=FR, 2=IT.
--changeset aurum:2026-12-03-migrate-locale-to-string
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_locale_check;
ALTER TABLE users ADD COLUMN locale_code VARCHAR(5);
UPDATE users SET locale_code = CASE locale WHEN 0 THEN 'EN_US' WHEN 1 THEN 'FR' WHEN 2 THEN 'IT' ELSE 'EN_US' END;
ALTER TABLE users DROP COLUMN locale;
ALTER TABLE users RENAME COLUMN locale_code TO locale;
ALTER TABLE users ALTER COLUMN locale SET NOT NULL;
--rollback (not reversible - data migration)
