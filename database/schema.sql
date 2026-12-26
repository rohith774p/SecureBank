-- Run once using a database administrator on MySQL 8.0+.
CREATE DATABASE IF NOT EXISTS securebank CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
USE securebank;

CREATE TABLE IF NOT EXISTS users (
    id CHAR(36) PRIMARY KEY,
    username VARCHAR(40) NOT NULL UNIQUE,
    display_name VARCHAR(80) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role ENUM('CUSTOMER','ADMIN') NOT NULL,
    failed_attempts INT NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    locked_until_ms BIGINT NULL,
    admin_slot TINYINT GENERATED ALWAYS AS (CASE WHEN role = 'ADMIN' THEN 1 ELSE NULL END) STORED,
    UNIQUE (admin_slot)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS accounts (
    account_number CHAR(34) PRIMARY KEY,
    owner_id CHAR(36) NOT NULL UNIQUE,
    account_type ENUM('SAVINGS','CURRENT') NOT NULL,
    balance DECIMAL(14,2) NOT NULL CHECK (balance >= 0),
    FOREIGN KEY (owner_id) REFERENCES users(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS transactions (
    ledger_seq BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id CHAR(36) NOT NULL UNIQUE,
    account_number CHAR(34) NOT NULL,
    kind ENUM('DEPOSIT','WITHDRAWAL','TRANSFER_OUT','TRANSFER_IN') NOT NULL,
    amount DECIMAL(14,2) NOT NULL CHECK (amount > 0),
    balance_after DECIMAL(14,2) NOT NULL CHECK (balance_after >= 0),
    reference_id CHAR(36) NOT NULL,
    created_ms BIGINT NOT NULL,
    INDEX idx_history (account_number, ledger_seq),
    INDEX idx_reference (reference_id),
    FOREIGN KEY (account_number) REFERENCES accounts(account_number)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS audit_events (
    audit_seq BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id CHAR(36) NOT NULL UNIQUE,
    created_ms BIGINT NOT NULL,
    actor VARCHAR(64) NOT NULL,
    action_name VARCHAR(48) NOT NULL,
    result VARCHAR(24) NOT NULL
) ENGINE=InnoDB;

-- Create a runtime user separately with a strong unique password (not root).
-- Example, change the placeholder before running:
-- CREATE USER 'securebank_app'@'localhost' IDENTIFIED BY 'REPLACE_WITH_LONG_RANDOM_PASSWORD';
-- GRANT SELECT, INSERT ON securebank.users TO 'securebank_app'@'localhost';
-- GRANT UPDATE (failed_attempts, locked_until_ms) ON securebank.users TO 'securebank_app'@'localhost';
-- GRANT SELECT, INSERT ON securebank.accounts TO 'securebank_app'@'localhost';
-- GRANT UPDATE (balance) ON securebank.accounts TO 'securebank_app'@'localhost';
-- GRANT SELECT, INSERT ON securebank.transactions TO 'securebank_app'@'localhost';
-- GRANT SELECT, INSERT ON securebank.audit_events TO 'securebank_app'@'localhost';
