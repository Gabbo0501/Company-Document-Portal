ALTER TABLE file_versions
    ADD COLUMN ai_processing_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN ai_summary TEXT,
    ADD COLUMN ai_tags VARCHAR(1000),
    ADD COLUMN ai_sensitivity VARCHAR(30),
    ADD COLUMN ai_processed_at TIMESTAMP,
    ADD COLUMN ai_error_message VARCHAR(500);
