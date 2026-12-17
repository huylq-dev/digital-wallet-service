-- The first ADMIN (brief section 4 item 7). It has no wallet.
-- '!unusable' is not a valid BCrypt hash, so nobody can log in as admin until the application sets
-- the real hash at startup from the ADMIN_INITIAL_PASSWORD environment variable. No password lives in git.

INSERT INTO users (username, password_hash, role)
VALUES ('admin', '!unusable', 'ADMIN');
