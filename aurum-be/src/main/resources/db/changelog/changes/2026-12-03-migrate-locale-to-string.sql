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
--rollback ALTER TABLE users DROP CONSTRAINT IF EXISTS users_locale_check;
--rollback ALTER TABLE users ADD COLUMN locale_ordinal SMALLINT;
--rollback UPDATE users SET locale_ordinal = CASE locale WHEN 'EN_US' THEN 0 WHEN 'FR' THEN 1 WHEN 'IT' THEN 2 ELSE 0 END;
--rollback ALTER TABLE users DROP COLUMN locale;
--rollback ALTER TABLE users RENAME COLUMN locale_ordinal TO locale;
--rollback ALTER TABLE users ALTER COLUMN locale SET NOT NULL;
--rollback ALTER TABLE users ALTER COLUMN locale SET DEFAULT 0;
--rollback ALTER TABLE users ADD CONSTRAINT users_locale_check CHECK (locale BETWEEN 0 AND 2);
