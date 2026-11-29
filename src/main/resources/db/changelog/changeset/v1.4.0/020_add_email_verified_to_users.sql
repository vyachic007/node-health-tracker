--liquibase formatted sql

--changeset vyacheslav_borisov_28_11_2026:020-add-email-verified-to-users
ALTER TABLE users
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

--rollback ALTER TABLE users DROP COLUMN email_verified;
