CREATE TABLE users
(
    id            UUID                        NOT NULL,
    full_name     VARCHAR(255)                NOT NULL,
    email         VARCHAR(255)                NOT NULL,
    role          VARCHAR(255)                NOT NULL,
    organization  VARCHAR(255),
    department    VARCHAR(255),
    storage_quota BIGINT,
    notes         VARCHAR(255),
    created_at    TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    updated_at    TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    deleted       BOOLEAN                     NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id)
);

ALTER TABLE users
    ADD CONSTRAINT uc_users_email UNIQUE (email);