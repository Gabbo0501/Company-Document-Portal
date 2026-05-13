CREATE TABLE file_shares
(
    id          UUID                        NOT NULL,
    file_id     UUID                        NOT NULL,
    shared_with VARCHAR(255)                NOT NULL,

    permission  VARCHAR(255)             NOT NULL,

    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT pk_file_shares PRIMARY KEY (id)
);

ALTER TABLE file_shares
    ADD CONSTRAINT uk_file_shares_file_user UNIQUE (file_id, shared_with);

ALTER TABLE file_shares
    ADD CONSTRAINT fk_file_shares_file FOREIGN KEY (file_id) REFERENCES files (id);