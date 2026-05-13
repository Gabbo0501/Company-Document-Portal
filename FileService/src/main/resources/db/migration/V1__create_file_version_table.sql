CREATE TABLE file_versions
(
    id             UUID                        NOT NULL,
    file_id        UUID                        NOT NULL,
    version_number BIGINT                      NOT NULL,
    size           BIGINT                      NOT NULL,
    checksum       VARCHAR(255)                NOT NULL,
    content_type   VARCHAR(255)                NOT NULL,
    filename       VARCHAR(255)                NOT NULL,
    object_key     VARCHAR(255)                NOT NULL,

    upload_date    TIMESTAMP WITH TIME ZONE    NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE    NOT NULL,

    CONSTRAINT pk_file_versions PRIMARY KEY (id)
);

ALTER TABLE file_versions
    ADD CONSTRAINT uc_file_versions_object_key UNIQUE (object_key);

ALTER TABLE file_versions
    ADD CONSTRAINT uq_file_versions_file_version UNIQUE (file_id, version_number);