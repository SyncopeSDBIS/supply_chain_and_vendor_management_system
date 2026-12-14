-- Progressive account lockout columns for distributed brute-force protection (UTC epoch seconds)
ALTER TABLE securitate_utilizatori
    ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS locked_until_epoch BIGINT NULL;
