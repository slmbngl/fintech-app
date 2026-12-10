-- Wrong answers to the phone check; the link is burned after too many.
ALTER TABLE password_reset_tokens ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0;