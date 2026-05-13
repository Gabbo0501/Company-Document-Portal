-- Add manual validation fields for AI metadata
ALTER TABLE file_versions
    ADD COLUMN ai_validation_accepted BOOLEAN,
    ADD COLUMN ai_validation_feedback TEXT,
    ADD COLUMN ai_validated_at TIMESTAMP,
    ADD COLUMN ai_validated_by VARCHAR(100);

CREATE INDEX idx_file_versions_ai_validated_at ON file_versions(ai_validated_at);

