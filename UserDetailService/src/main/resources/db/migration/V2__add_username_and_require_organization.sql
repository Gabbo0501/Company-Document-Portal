ALTER TABLE users
    ADD COLUMN username VARCHAR(255);

UPDATE users
SET username = CASE
    WHEN POSITION('@' IN email) > 0 THEN LEFT(email, POSITION('@' IN email) - 1)
    ELSE email
END
WHERE username IS NULL;

UPDATE users
SET organization = 'Unknown'
WHERE organization IS NULL OR organization = '';

ALTER TABLE users
    ALTER COLUMN username SET NOT NULL;

ALTER TABLE users
    ALTER COLUMN organization SET NOT NULL;

ALTER TABLE users
    ADD CONSTRAINT uc_users_username UNIQUE (username);
