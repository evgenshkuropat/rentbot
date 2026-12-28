-- Existing PostgreSQL deployments with schema updates disabled. Run in autocommit mode.
ALTER TABLE sent_log ADD COLUMN IF NOT EXISTS pending_until timestamptz;
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_sent_log_pending_until
    ON sent_log (pending_until) WHERE pending_until IS NOT NULL;
