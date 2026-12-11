-- Social signup collects no caregiver contact details; existing rows keep their values.
ALTER TABLE account
    MODIFY COLUMN phone_number VARCHAR(30) NULL DEFAULT NULL,
    MODIFY COLUMN gender VARCHAR(20) NULL DEFAULT NULL,
    MODIFY COLUMN birth_date DATE NULL DEFAULT NULL,
    MODIFY COLUMN address VARCHAR(255) NULL DEFAULT NULL;

CREATE TABLE social_auth (
    id BIGINT NOT NULL AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    provider VARCHAR(30) NOT NULL,
    provider_id VARCHAR(191) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_social_provider UNIQUE (provider, provider_id),
    INDEX idx_social_account (account_id),
    CONSTRAINT fk_social_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_bin;
