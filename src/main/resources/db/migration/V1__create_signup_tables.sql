CREATE TABLE account (
    id BIGINT NOT NULL AUTO_INCREMENT,
    uuid CHAR(36) NOT NULL,
    status VARCHAR(20) NOT NULL,
    name VARCHAR(100) NOT NULL,
    phone_number VARCHAR(30) NOT NULL,
    gender VARCHAR(20) NOT NULL,
    birth_date DATE NOT NULL,
    address VARCHAR(255) NOT NULL,
    email VARCHAR(254) COLLATE utf8mb4_0900_bin NOT NULL,
    terms_agreed TINYINT(1) NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    deleted_at DATETIME NULL DEFAULT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_account_uuid UNIQUE (uuid),
    CONSTRAINT uk_account_email UNIQUE (email),
    INDEX idx_account_status_created (status, created_at),
    INDEX idx_account_phone (phone_number)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_bin;

CREATE TABLE login_credential (
    id BIGINT NOT NULL AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    login_id VARCHAR(100) COLLATE utf8mb4_0900_as_ci NOT NULL,
    password_hash VARCHAR(255) NULL DEFAULT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_login_account UNIQUE (account_id),
    CONSTRAINT uk_login_id UNIQUE (login_id),
    CONSTRAINT fk_login_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_bin;

CREATE TABLE user_profile (
    id BIGINT NOT NULL AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    nickname VARCHAR(50) COLLATE utf8mb4_0900_as_ci NOT NULL,
    user_type VARCHAR(20) NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_profile_account UNIQUE (account_id),
    CONSTRAINT uk_profile_nickname UNIQUE (nickname),
    INDEX idx_profile_type (user_type, nickname),
    CONSTRAINT fk_profile_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_bin;
