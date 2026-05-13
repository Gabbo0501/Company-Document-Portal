CREATE TABLE document_events (
                                 id UUID PRIMARY KEY,
                                 file_id UUID NOT NULL,
                                 event_type VARCHAR(255) NOT NULL,
                                 message VARCHAR(2000),
                                 trace_id VARCHAR(255),
                                 created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_document_events_file_id ON document_events(file_id);