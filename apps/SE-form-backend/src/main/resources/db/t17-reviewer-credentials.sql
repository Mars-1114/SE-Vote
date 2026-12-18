-- Apply once to an existing post-T16 database before starting T17.
-- Existing reviewers use their current password and change it at their next login.
BEGIN;
ALTER TABLE reviewer
    ADD COLUMN IF NOT EXISTS must_change_password boolean NOT NULL DEFAULT true,
    ADD COLUMN IF NOT EXISTS credential_version uuid NOT NULL DEFAULT gen_random_uuid();
COMMIT;
