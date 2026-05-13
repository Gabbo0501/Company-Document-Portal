ALTER TABLE files
    ADD COLUMN organization VARCHAR(255);

ALTER TABLE uploads
    ADD COLUMN organization VARCHAR(255);
