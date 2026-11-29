--liquibase formatted sql

--changeset vyacheslav_borisov_29_11_2026:023-add-registration-pending-to-users
ALTER TABLE users
    ADD COLUMN registration_pending BOOLEAN NOT NULL DEFAULT FALSE;

--rollback ALTER TABLE users DROP COLUMN registration_pending;
