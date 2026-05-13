CREATE TABLE processing_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    file_id UUID NOT NULL,
    file_version_id UUID NOT NULL,
    owner_user_id UUID NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    attempt_number INTEGER NOT NULL DEFAULT 1,
    duration_ms BIGINT,
    error_message TEXT,
    error_details TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
