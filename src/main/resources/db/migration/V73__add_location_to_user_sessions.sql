-- V73: Add location field to user_sessions for accurate active login place reporting
ALTER TABLE user_sessions
    ADD COLUMN IF NOT EXISTS location VARCHAR(160);
