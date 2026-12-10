-- Apply before deploying Auth #40. Existing accounts are not migrated to Member.
ALTER TABLE account
    ADD COLUMN profile_setup_status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED',
    ADD INDEX idx_account_profile_setup (profile_setup_status, id);

-- Member owns nickname uniqueness. Auth retains the initial signup nickname only.
ALTER TABLE user_profile DROP INDEX uk_profile_nickname;
