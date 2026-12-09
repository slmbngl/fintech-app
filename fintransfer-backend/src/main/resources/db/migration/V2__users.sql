-- Login accounts. A CUSTOMER login belongs to exactly one customer; a MANAGER login to none.
CREATE TABLE users (
    id             BIGSERIAL    PRIMARY KEY,
    email          VARCHAR(255) NOT NULL,
    password_hash  VARCHAR(100) NOT NULL,
    role           VARCHAR(20)  NOT NULL,
    customer_id    BIGINT       REFERENCES customers (id),
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_users_role CHECK (role IN ('MANAGER', 'CUSTOMER')),
    CONSTRAINT ck_users_role_customer CHECK (
        (role = 'CUSTOMER' AND customer_id IS NOT NULL) OR (role = 'MANAGER' AND customer_id IS NULL))
);
CREATE UNIQUE INDEX uq_users_email_lower ON users (LOWER(email));
CREATE UNIQUE INDEX uq_users_customer_id ON users (customer_id) WHERE customer_id IS NOT NULL;
