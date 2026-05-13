ALTER TABLE file_versions
    ADD CONSTRAINT fk_file_versions_file FOREIGN KEY (file_id) REFERENCES files (id);