-- Hibernate maps String to VARCHAR; CHAR(64) failed schema validation. Hex hashes are always exactly 64 characters.
ALTER TABLE password_reset_tokens ALTER COLUMN token_hash TYPE VARCHAR(64);