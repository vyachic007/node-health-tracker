--liquibase formatted sql

--changeset vyacheslav_borisov_28_11_2026:022-normalize-existing-user-emails
UPDATE users
SET email = LOWER(TRIM(email))
WHERE email <> LOWER(TRIM(email));

UPDATE password_reset_tokens
SET used_at = CURRENT_TIMESTAMP
WHERE used_at IS NULL;
