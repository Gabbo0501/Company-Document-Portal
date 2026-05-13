CREATE TABLE uploads
(
    id                UUID                        NOT NULL,
    owner_id          VARCHAR(255),
    department        VARCHAR(255),

    status            VARCHAR(255)                NOT NULL,
    merge_mode        VARCHAR(255)                NOT NULL,

    size              BIGINT                      NOT NULL,
    total_offset      BIGINT                      NOT NULL,
    metadata          TEXT,
    meta_filename     VARCHAR(255),
    meta_content_type VARCHAR(255),
    meta_checksum     VARCHAR(255),
    temp_object_key   VARCHAR(255),
    target_file_id    UUID,

    created_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at        TIMESTAMP WITH TIME ZONE,

    CONSTRAINT pk_uploads PRIMARY KEY (id)
);

ALTER TABLE uploads
    ADD CONSTRAINT fk_uploads_target_file FOREIGN KEY (target_file_id) REFERENCES files (id);