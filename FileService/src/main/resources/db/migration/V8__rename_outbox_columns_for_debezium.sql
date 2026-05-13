ALTER TABLE files_outbox_events RENAME COLUMN aggregate_type TO aggregatetype;
ALTER TABLE files_outbox_events RENAME COLUMN aggregate_id TO aggregateid;
ALTER TABLE files_outbox_events RENAME COLUMN created_at TO createdat;

