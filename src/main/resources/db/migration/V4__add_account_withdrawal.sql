ALTER TABLE account
    ADD COLUMN withdrawal_cleanup_pending TINYINT(1) NOT NULL DEFAULT 0,
    ADD INDEX idx_account_withdrawal_cleanup (withdrawal_cleanup_pending, status, id);
