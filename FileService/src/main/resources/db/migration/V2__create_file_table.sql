CREATE TABLE files
(
    id                  UUID                        NOT NULL,
    owner_id            VARCHAR(255)                NOT NULL,
    current_version_id  UUID,
    latest_filename     VARCHAR(255),
    latest_checksum     VARCHAR(255),
    latest_content_type VARCHAR(255),
    latest_size         BIGINT,
    department          VARCHAR(255),
    deleted             BOOLEAN                     NOT NULL DEFAULT FALSE,
    sharing_rules_json  TEXT,

    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT pk_files PRIMARY KEY (id)
);

ALTER TABLE files
    ADD CONSTRAINT uc_files_current_version UNIQUE (current_version_id);

ALTER TABLE files
    ADD CONSTRAINT fk_files_current_version FOREIGN KEY (current_version_id) REFERENCES file_versions (id);