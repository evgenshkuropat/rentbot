-- PostgreSQL, existing installations with Hibernate schema updates disabled.
-- Run before deployment, in autocommit mode (CONCURRENTLY cannot run in a transaction).
ALTER TABLE sent_log ADD COLUMN IF NOT EXISTS flat_fingerprint varchar(64);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sent_log_user_flat_time
    ON sent_log (telegram_user_id, flat_fingerprint, sent_at);
